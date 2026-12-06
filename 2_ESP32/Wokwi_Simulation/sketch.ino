// =====================================================================
//  Smart Gym squat sensor - Wokwi SIMULATION version (no WiFi, no server)
//  Same sensors, wiring, angle maths and judging rules as TwoSensorSquat.ino.
//  Results are printed to the Serial Monitor instead of being sent to Java.
//
//  How to squat in the simulation: click a sensor while it runs and move
//  its acceleration sliders (see the table printed at start-up).
// =====================================================================
#include <Wire.h>

const float DEPTH_SCALE = 1.8;   // makes a parallel squat read about 90 degrees
const float BACK_SCALE  = 1.0;
const float START_ANGLE = 40;    // rep starts when the thigh passes this
const float END_ANGLE   = 25;    // rep ends when the thigh comes back above this
const float GOOD_DEPTH  = 80;    // thigh must reach this for a CORRECT rep
const float MAX_LEAN    = 45;    // back lean above this = WRONG

struct Imu {
  uint8_t addr;
  bool present;
  float g0x, g0y, g0z;   // standing reference
  float fx, fy, fz;      // smoothed reading
};

Imu thigh = { 0x68, false };
Imu back  = { 0x69, false };

bool inRep = false;
float maxThigh = 0, maxBack = 0;
unsigned long repStart = 0, lastLive = 0;
int reps = 0, correct = 0;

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

void calibrate(Imu &s) {
  if (!s.present) return;
  float x, y, z;
  s.g0x = s.g0y = s.g0z = 0;
  for (int i = 0; i < 100; i++) {
    readAccel(s.addr, x, y, z);
    s.g0x += x; s.g0y += y; s.g0z += z;
    delay(10);
  }
  s.g0x /= 100; s.g0y /= 100; s.g0z /= 100;
  s.fx = s.g0x; s.fy = s.g0y; s.fz = s.g0z;
}

// angle between the current gravity vector and the standing one (degrees)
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

void setup() {
  Serial.begin(115200);
  Wire.begin(21, 22);

  thigh.present = initIMU(0x68);
  back.present  = initIMU(0x69);
  if (!thigh.present) { Serial.println("Thigh sensor (0x68) not responding!"); while (1) delay(10); }
  Serial.println("Thigh sensor OK (0x68)");
  Serial.println(back.present ? "Back sensor OK (0x69)" : "No back sensor - thigh only mode");

  Serial.println("Stand straight - calibrating (keep sliders at x=0, y=0, z=1)...");
  delay(1000);
  calibrate(thigh);
  calibrate(back);
  Serial.println("Ready! Start squatting.");
  Serial.println("Click the THIGH sensor, keep Z = 1 and move only X:");
  Serial.println("  Good squat : X = 1.2   (thigh ~90 deg -> GREEN)");
  Serial.println("  Half squat : X = 0.7   (thigh ~63 deg -> RED)");
  Serial.println("  Stand up   : X = 0     (ends the rep - always stand between reps)");
  Serial.println("Lean forward: click the BACK sensor, set X = 1.5 during a good squat");
  Serial.println("--------------------------------------------------------------");
}

void loop() {
  float raw = angleOf(thigh);
  if (raw < 0) { delay(50); return; }
  float t = min(raw * DEPTH_SCALE, 120.0f);
  float bRaw = angleOf(back);
  float b = bRaw < 0 ? -1 : min(bRaw * BACK_SCALE, 90.0f);

  // live data, the same message the real ESP32 sends over UDP 5005
  if (millis() - lastLive > 1000) {
    lastLive = millis();
    if (b >= 0) Serial.printf("U1|THIGH=%.1f|BACK=%.1f\n", t, b);
    else        Serial.printf("U1|THIGH=%.1f\n", t);
  }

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

      Serial.printf(">>> Rep %d: %s  depth %.0f  back %.0f", reps, result, maxThigh, maxBack);
      if (!deepEnough) Serial.print("  (go deeper)");
      if (!backOk) Serial.print("  (back leaning too far)");
      Serial.printf("  Score %d/%d\n", correct, reps);
      // the same message the real ESP32 sends to the Java server over TCP 6000
      Serial.printf("U1|%s|depth=%.0f|time=%lu|back=%.0f|reason=%s\n", result, maxThigh, ms, maxBack, reason);
      Serial.println(good ? "STATUS: GREEN (correct form)" : "STATUS: RED (wrong form)");
    }
  }
  delay(50);
}
