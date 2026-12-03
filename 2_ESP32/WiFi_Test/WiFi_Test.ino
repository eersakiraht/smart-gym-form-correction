// WiFi test - lists the networks the ESP32 can see and explains why a connection fails.
#include <WiFi.h>

const char* ssid = "YOUR_HOTSPOT_NAME";
const char* pass = "YOUR_HOTSPOT_PASSWORD";

void setup() {
  Serial.begin(115200);
  delay(1000);
  WiFi.mode(WIFI_STA);
  WiFi.disconnect();
  delay(100);

  Serial.println("Scanning for WiFi networks...");
  int n = WiFi.scanNetworks();
  bool seen = false;
  for (int i = 0; i < n; i++) {
    Serial.printf("  %d: \"%s\"  signal %d dBm  channel %d\n",
                  i + 1, WiFi.SSID(i).c_str(), WiFi.RSSI(i), WiFi.channel(i));
    if (WiFi.SSID(i) == ssid) seen = true;
  }
  if (n == 0) Serial.println("  No networks found at all!");
  Serial.println(seen ? ">> Your hotspot IS visible" :
                        ">> Your hotspot is NOT visible (off, 5 GHz, or name typed wrong)");

  Serial.printf("Connecting to \"%s\"...\n", ssid);
  WiFi.begin(ssid, pass);
  unsigned long start = millis();
  while (WiFi.status() != WL_CONNECTED && millis() - start < 15000) {
    delay(500);
    Serial.print(".");
  }
  Serial.println();

  switch (WiFi.status()) {
    case WL_CONNECTED:      Serial.println("CONNECTED! IP: " + WiFi.localIP().toString()); break;
    case WL_NO_SSID_AVAIL:  Serial.println("FAILED: hotspot name not found (check name / 2.4 GHz)"); break;
    case WL_CONNECT_FAILED: Serial.println("FAILED: wrong password"); break;
    case WL_DISCONNECTED:   Serial.println("FAILED: timed out (wrong password, or hotspot full)"); break;
    default:                Serial.printf("FAILED: status code %d\n", WiFi.status()); break;
  }
}

void loop() {}
