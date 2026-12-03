// I2C scanner - checks that both sensors are wired correctly.
// Expected: 0x68 (thigh) and 0x69 (back)
#include <Wire.h>

void setup() {
  Serial.begin(115200);
  Wire.begin(21, 22);   // SDA = D21, SCL = D22
  Wire.setClock(50000); // slower for long wires
  delay(500);
  Serial.println("I2C Scanner ready");
}

void loop() {
  Serial.println("Scanning...");
  int found = 0;
  for (byte addr = 1; addr < 127; addr++) {
    Wire.beginTransmission(addr);
    if (Wire.endTransmission() == 0) {
      Serial.print("Found device at 0x");
      if (addr < 16) Serial.print("0");
      Serial.print(addr, HEX);
      if (addr == 0x68) Serial.print("  <- thigh sensor");
      if (addr == 0x69) Serial.print("  <- back sensor");
      Serial.println();
      found++;
    }
  }
  if (found == 0) Serial.println("No devices found - check wiring");
  else Serial.printf("%d device(s) found\n", found);
  Serial.println();
  delay(2000);
}
