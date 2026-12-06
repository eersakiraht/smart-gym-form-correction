// =====================================================================
//  Squat form sensor - ESP32 + 2 MPU6050/MPU6500 (back sensor optional)
//
//  Thigh sensor : AD0 -> GND  (address 0x68)  - required
//  Back sensor  : AD0 -> 3V3  (address 0x69)  - optional, found automatically
//
//  Sends to the Java server (when one is found on the WiFi):
//    UDP 5005 : U1|THIGH=72.4|BACK=31.0               (live, 20 times a second)
//    TCP 6000 : U1|WRONG|depth=86|time=1500|back=58|reason=LEAN   (once per rep)
//               reason = OK, DEPTH (not deep enough), LEAN (back too far forward) or BOTH
//
//  Always sends over USB (115200 baud), for the GitHub Pages avatar (Web Serial):
//    ANGLE|72.4|31.0                                  (live)
//    REP|WRONG|86|5|4|58|LEAN    (result|depth|total|correct|back|reason)
//  It starts straight away; a server is optional and is looked for in the background.
// =====================================================================
#include <WiFi.h>
#include <WiFiUdp.h>
#include <Wire.h>
#include <Preferences.h>

// ====== CHANGE THESE ======
// Plug-and-play: the ESP32 makes its own WiFi. Connect the laptop to it and
// the ESP32 finds the server by itself - no IP address to type anywhere.
const bool  OWN_WIFI = true;
const char* AP_NAME  = "SmartGym-ESP32";
const char* AP_PASS  = "smartgym123";        // at least 8 characters

// Only used when OWN_WIFI = false (join a phone hotspot / router instead)
const char* ssid     = "YOUR_HOTSPOT_NAME";
const char* pass     = "YOUR_HOTSPOT_PASSWORD";
// ==========================

// ====== TUNING ======
const float DEPTH_SCALE = 1.8;  // makes a proper parallel squat read about 90 degrees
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
  for (int i = 0; i < 50; i++) {
    readAccel(s.addr, x, y, z);
    s.g0x += x; s.g0y += y; s.g0z += z;
    delay(10);
  }
  s.g0x /= 50; s.g0y /= 50; s.g0z /= 50;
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

// ---------- countdown with fast blinking LED ----------
void countdown(const char* msg, int seconds = 3) {
  Serial.println(msg);
  for (int i = seconds; i > 0; i--) {
    Serial.printf("  measuring in %d...\n", i);
    for (int k = 0; k < 5; k++) {
      digitalWrite(2, HIGH); delay(100);
      digitalWrite(2, LOW);  delay(100);
    }
  }
}

// ---------- find the Java server automatically (optional) ----------
// Tries the last server that worked, then each address on the network,
// and keeps the first connection that accepts TCP port 6000.
Preferences prefs;
IPAddress serverIP;
bool serverFound = false;

bool tryServer(IPAddress ip, int timeoutMs) {
  tcp.stop();
  if (tcp.connect(ip, TCP_PORT, timeoutMs)) {
    serverIP = ip; serverFound = true;
    prefs.putUInt("server", (uint32_t)ip);
    return true;
  }
  return false;
}

// One small search step, called from loop(): tries one address at most once a second,
// so the sensors keep running (and USB keeps sending) while there is no server.
unsigned long lastSearch = 0;
int searchIndex = 0;
void searchStep() {
  if (serverFound || millis() - lastSearch < 1000) return;
  lastSearch = millis();
  if (OWN_WIFI && WiFi.softAPgetStationNum() == 0) return;          // no laptop on the WiFi
  if (!OWN_WIFI && WiFi.status() != WL_CONNECTED) return;

  IPAddress me = OWN_WIFI ? WiFi.softAPIP() : WiFi.localIP();
  int first = OWN_WIFI ? 2 : 1, last = OWN_WIFI ? 10 : 254;
  IPAddress ip;
  uint32_t saved = prefs.getUInt("server", 0);
  if (searchIndex == 0 && saved) ip = IPAddress(saved);              // last server that worked first
  else ip = IPAddress(me[0], me[1], me[2], first + (searchIndex % (last - first + 1)));
  searchIndex++;
  if (ip == me) return;
  if (tryServer(ip, 120)) Serial.println("Server found at " + serverIP.toString());
}

// ---------- calibrate the standing position (0 degrees) ----------
// Runs at start-up, and again whenever the BOOT button is pressed:
// no restart, so the WiFi and the server connection stay up.
void recalibrate() {
  countdown("Stand straight, look forward and keep still...");
  Serial.println("Calibrating - stay completely still");
  digitalWrite(2, HIGH);                // solid LED = stay still
  delay(200);
  calibrate(thigh);
  calibrate(back);
  digitalWrite(2, LOW);                 // LED off = ready
  inRep = false;
  Serial.println("Ready! Start squatting.  (press BOOT to recalibrate)");
}

// ---------- send one rep result over TCP ----------
void sendRep(const char* result, const char* reason, float depth, float backLean, unsigned long ms) {
  if (!tcp.connected()) tcp.connect(serverIP, TCP_PORT, 200);
  if (!tcp.connected()) { Serial.println("(server not reachable - rep not saved)"); return; }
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

  prefs.begin("smartgym", false);

  if (OWN_WIFI) {
    WiFi.mode(WIFI_AP);
    WiFi.softAP(AP_NAME, AP_PASS);
    Serial.printf("WiFi \"%s\" is on (password %s). Connect the laptop to it.\n", AP_NAME, AP_PASS);
  } else {
    WiFi.begin(ssid, pass);                // joins in the background
    Serial.printf("Joining WiFi \"%s\" in the background\n", ssid);
  }

  pinMode(0, INPUT_PULLUP);             // BOOT button = recalibrate later without restarting
  recalibrate();
}

// ---------- keep the server connection alive ----------
unsigned long lastCheck = 0;
int failedChecks = 0;
void keepConnected() {
  if (!serverFound || millis() - lastCheck < 3000) return;
  lastCheck = millis();
  if (tcp.connected()) { failedChecks = 0; return; }
  if (tcp.connect(serverIP, TCP_PORT, 120)) { failedChecks = 0; Serial.println("Reconnected to server"); return; }
  if (++failedChecks >= 3) {               // server stopped or laptop left: search again
    Serial.println("Server lost - searching in the background");
    serverFound = false; failedChecks = 0;
  }
}

void loop() {
  if (digitalRead(0) == LOW) {          // BOOT button pressed
    while (digitalRead(0) == LOW) delay(10);   // wait for release
    recalibrate();
  }
  float raw = angleOf(thigh);
  if (raw < 0) { delay(50); return; }
  float t = min(raw * DEPTH_SCALE, 120.0f);          // corrected thigh angle
  float bRaw = angleOf(back);
  float b = bRaw < 0 ? -1 : min(bRaw * BACK_SCALE, 90.0f);   // back lean, -1 = no sensor

  // live angles -> USB (web page) and UDP (server, if found)
  Serial.printf("ANGLE|%.1f|%.1f\n", t, b);
  searchStep();
  keepConnected();
  if (serverFound) {
    udp.beginPacket(serverIP, UDP_PORT);
    if (b >= 0) udp.printf("U1|THIGH=%.1f|BACK=%.1f", t, b);
    else        udp.printf("U1|THIGH=%.1f", t);
    udp.endPacket();
  }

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

      Serial.printf("REP|%s|%.0f|%d|%d|%.0f|%s\n", result, maxThigh, reps, correct, back.present ? maxBack : -1.0f, reason);
      if (serverFound) sendRep(result, reason, maxThigh, maxBack, ms);
    }
  }
  delay(50);
}
