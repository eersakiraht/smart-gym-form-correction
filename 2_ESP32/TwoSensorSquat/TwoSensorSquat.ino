// =====================================================================
//  Squat form sensor - ESP32 + 2 MPU6050/MPU6500 (back sensor optional)
//
//  Thigh sensor : AD0 -> GND  (address 0x68)  - required
//  Back sensor  : AD0 -> 3V3  (address 0x69)  - optional, found automatically
//
//  Sends to the Java server:
//    UDP 5005 : U1|THIGH=72.4|BACK=31.0               (live, 20 times a second)
//    TCP 6000 : U1|WRONG|depth=86|time=1500|back=58|reason=LEAN   (once per rep)
//               reason = OK, DEPTH (not deep enough), LEAN (back too far forward) or BOTH
// =====================================================================
#include <WiFi.h>
#include <WiFiUdp.h>
#include <Wire.h>

// ====== CHANGE THESE ======
const char* ssid      = "YOUR_HOTSPOT_NAME";
const char* pass      = "YOUR_HOTSPOT_PASSWORD";
const char* LAPTOP_IP = "10.63.27.194";
// ==========================

// ====== TUNING ======
float DEPTH_SCALE = 1.8;        // fallback only - measured automatically at startup (chair step)
const float PARALLEL_ANGLE = 90; // thigh parallel to the floor = 90 degrees
const float BACK_SCALE  = 1.0;  // usually 1.0 - the back is flat, so the sensor follows it well
const float START_ANGLE = 40;   // rep starts when the thigh passes this
const float END_ANGLE   = 25;   // rep ends when the thigh comes back above this
const float GOOD_DEPTH  = 80;   // thigh must reach this for a CORRECT rep
const float MAX_LEAN    = 45;   // back lean above this = WRONG
// ====================

const int UDP_PORT = 5005;
const int TCP_PORT = 6000;

const uint8_t THIGH_ADDR = 0x68;
const uint8_t BACK_ADDR  = 0x69;

WiFiUDP udp;
WiFiClient tcp;

struct Imu {
  uint8_t addr;
  bool present;
  float g0x, g0y, g0z;   // standing reference
  float fx, fy, fz;      // smoothed reading
};

Imu thigh = { THIGH_ADDR, false };
Imu back  = { BACK_ADDR,  false };

bool inRep = false;
float maxThigh = 0, maxBack = 0;
unsigned long repStart = 0;
int reps = 0, correct = 0;

// ---------- sensor access (works for MPU6050 and MPU6500) ----------
void writeReg(uint8_t addr, uint8_t reg, uint8_t val) {
  Wire.beginTransmission(addr); Wire.write(reg); Wire.write(val); Wire.endTransmission();
}

bool initIMU(uint8_t addr) {
  Wire.beginTransmission(addr); Wire.write(0x6B); Wire.write(0x00);   // wake up
  if (Wire.endTransmission() != 0) return false;
  delay(100);
  writeReg(addr, 0x1C, 0x08);   // +-4g
  writeReg(addr, 0x1D, 0x05);   // smoothing filter
  return true;
}

bool readAccel(uint8_t addr, float &x, float &y, float &z) {
  Wire.beginTransmission(addr); Wire.write(0x3B);
  if (Wire.endTransmission(false) != 0) return false;
  if (Wire.requestFrom((int)addr, 6) != 6) return false;
  int16_t ax = (Wire.read() << 8) | Wire.read();
  int16_t ay = (Wire.read() << 8) | Wire.read();
  int16_t az = (Wire.read() << 8) | Wire.read();
  x = ax / 8192.0; y = ay / 8192.0; z = az / 8192.0;
  return true;
}

// ---------- calibration: remember the standing direction ----------
void calibrate(Imu &s) {
  if (!s.present) return;
  float x, y, z;
  s.g0x = s.g0y = s.g0z = 0;
  for (int i = 0; i < 100; i++) {
    readAccel(s.addr, x, y, z);
    s.g0x += x; s.g0y += y; s.g0z += z;
    delay(20);
  }
  s.g0x /= 100; s.g0y /= 100; s.g0z /= 100;
  s.fx = s.g0x; s.fy = s.g0y; s.fz = s.g0z;
}

// ---------- tilt from standing, in degrees (-1 if not available) ----------
float angleOf(Imu &s) {
  float x, y, z;
  if (!s.present || !readAccel(s.addr, x, y, z)) return -1;
  s.fx = 0.8 * s.fx + 0.2 * x;
  s.fy = 0.8 * s.fy + 0.2 * y;
  s.fz = 0.8 * s.fz + 0.2 * z;
  float dot = s.fx * s.g0x + s.fy * s.g0y + s.fz * s.g0z;
  float n1 = sqrt(s.fx * s.fx + s.fy * s.fy + s.fz * s.fz);
  float n0 = sqrt(s.g0x * s.g0x + s.g0y * s.g0y + s.g0z * s.g0z);
  return acos(constrain(dot / (n1 * n0), -1.0, 1.0)) * 180.0 / PI;
}

// ---------- average raw thigh tilt over ~1.2 s (for the chair step) ----------
float averageRaw(Imu &s) {
  for (int i = 0; i < 20; i++) { angleOf(s); delay(20); }   // let the filter settle
  float sum = 0; int n = 0;
  for (int i = 0; i < 60; i++) {
    float a = angleOf(s);
    if (a >= 0) { sum += a; n++; }
    delay(20);
  }
  return n ? sum / n : -1;
}

// ---------- countdown with fast blinking LED ----------
void countdown(const char* msg) {
  Serial.println(msg);
  for (int i = 5; i > 0; i--) {
    Serial.printf("  measuring in %d...\n", i);
    for (int k = 0; k < 5; k++) {
      digitalWrite(2, HIGH); delay(100);
      digitalWrite(2, LOW);  delay(100);
    }
  }
}

// ---------- send one rep result over TCP ----------
void sendRep(const char* result, const char* reason, float depth, float backLean, unsigned long ms) {
  if (!tcp.connected()) tcp.connect(LAPTOP_IP, TCP_PORT);
  if (!tcp.connected()) { Serial.println("(TCP not connected - is ServerMain running?)"); return; }
  if (back.present)
    tcp.printf("U1|%s|depth=%.0f|time=%lu|back=%.0f|reason=%s\n", result, depth, ms, backLean, reason);
  else
    tcp.printf("U1|%s|depth=%.0f|time=%lu|reason=%s\n", result, depth, ms, reason);
}

void setup() {
  Serial.begin(115200);
  pinMode(2, OUTPUT);
  Wire.begin(21, 22);
  Wire.setClock(50000);   // slower = more reliable on long wires

  thigh.present = initIMU(THIGH_ADDR);
  back.present  = initIMU(BACK_ADDR);
  if (!thigh.present) { Serial.println("Thigh sensor (0x68) not responding!"); while (1) delay(10); }
  Serial.println("Thigh sensor OK (0x68)");
  Serial.println(back.present ? "Back sensor OK (0x69)" : "No back sensor - thigh only mode");

  WiFi.begin(ssid, pass);
  Serial.print("Connecting to WiFi");
  while (WiFi.status() != WL_CONNECTED) {
    digitalWrite(2, !digitalRead(2));   // blinking LED = connecting
    delay(300);
    Serial.print(".");
  }
  Serial.println("\nWiFi OK: " + WiFi.localIP().toString());

  // STEP 1: standing = 0 degrees
  countdown("STEP 1: stand straight, look forward...");
  Serial.println("Calibrating standing - stay completely still");
  digitalWrite(2, HIGH);                // solid LED = stay still
  delay(500);
  calibrate(thigh);
  calibrate(back);
  digitalWrite(2, LOW);

  // STEP 2: sit on a chair, thigh parallel to the floor = 90 degrees
  countdown("STEP 2: sit on the chair, thighs parallel to the floor, back straight...");
  Serial.println("Measuring parallel - stay completely still");
  digitalWrite(2, HIGH);
  float rawParallel = averageRaw(thigh);
  digitalWrite(2, LOW);

  if (rawParallel >= 30 && rawParallel <= 100) {
    DEPTH_SCALE = PARALLEL_ANGLE / rawParallel;
    Serial.printf("Parallel raw = %.1f  ->  DEPTH_SCALE = %.2f\n", rawParallel, DEPTH_SCALE);
  } else {
    Serial.printf("Parallel raw = %.1f looks wrong - using fallback DEPTH_SCALE %.2f\n", rawParallel, DEPTH_SCALE);
  }

  countdown("STEP 3: stand up straight...");
  Serial.println("Ready! Start squatting.");

  tcp.connect(LAPTOP_IP, TCP_PORT);
}

void loop() {
  float raw = angleOf(thigh);
  if (raw < 0) { delay(50); return; }
  float t = min(raw * DEPTH_SCALE, 120.0f);          // corrected thigh angle
  float bRaw = angleOf(back);
  float b = bRaw < 0 ? -1 : min(bRaw * BACK_SCALE, 90.0f);   // back lean, -1 = no sensor

  // live angles -> UDP
  udp.beginPacket(LAPTOP_IP, UDP_PORT);
  if (b >= 0) udp.printf("U1|THIGH=%.1f|BACK=%.1f", t, b);
  else        udp.printf("U1|THIGH=%.1f", t);
  udp.endPacket();

  // rep detection -> TCP
  if (!inRep && t > START_ANGLE) {
    inRep = true; maxThigh = t; maxBack = (b > 0 ? b : 0); repStart = millis();
  }
  if (inRep) {
    if (t > maxThigh) maxThigh = t;
    if (b > maxBack) maxBack = b;
    if (t < END_ANGLE) {
      inRep = false; reps++;
      unsigned long ms = millis() - repStart;
      bool deepEnough = maxThigh >= GOOD_DEPTH;
      bool backOk = !back.present || maxBack <= MAX_LEAN;
      bool good = deepEnough && backOk;
      if (good) correct++;

      const char* result = good ? "CORRECT" : "WRONG";
      const char* reason = good ? "OK" : (!deepEnough && !backOk ? "BOTH" : (!deepEnough ? "DEPTH" : "LEAN"));

      Serial.printf(">>> Rep %d: %s  depth %.0f (raw %.0f)", reps, result, maxThigh, maxThigh / DEPTH_SCALE);
      if (back.present) Serial.printf("  back %.0f", maxBack);
      if (!deepEnough) Serial.print("  (go deeper)");
      if (!backOk) Serial.print("  (back leaning too far)");
      Serial.printf("  Score %d/%d\n", correct, reps);

      sendRep(result, reason, maxThigh, maxBack, ms);
    }
  }
  delay(50);
}
