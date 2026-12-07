# Smart Gym Exercise Form Correction System
### Real-time Unity avatar feedback using Java Networking, RMI and JDBC

Two motion sensors (thigh + upper back) on an ESP32 judge every squat.
A Java server saves each rep to MySQL and drives a Unity avatar that squats with you
and flashes **green (correct)** or **red (wrong)**.

```
MPU6050 thigh (0x68) ─┐                 UDP 5005 (live angles)      UDP 6001
                      ├─ ESP32 ── WiFi ─────────────────► Java server ─────────► Unity avatar
MPU6050 back  (0x69) ─┘                 TCP 6000 (rep results)       │
                                                                      ├─ JDBC ─► MySQL (gymform)
                                                                      └─ RMI 1099 ◄─ Trainer Console
```

---

## 0. Plug-and-play demo (evaluator's laptop)

Nothing to edit, no Arduino IDE, no IP addresses. The ESP32 makes its own WiFi and finds the
server by itself.

**One time, with internet:**
1. Install **Docker Desktop** and start it.
2. ```bash
   git clone https://github.com/eersakiraht/smart-gym-form-correction
   cd smart-gym-form-correction
   cp .env.example .env
   docker compose up -d --build
   ```
   This downloads MySQL, creates the `gymform` tables and starts the Java server. It restarts on its own
   whenever Docker Desktop starts.
3. Open **Command Prompt as administrator** (right-click → Run as administrator) and allow the ports
   through Windows Firewall, so the ESP32 and the avatar can reach the server:
   ```
   netsh advfirewall firewall add rule name="SmartGym TCP 6000" dir=in action=allow protocol=TCP localport=6000
   netsh advfirewall firewall add rule name="SmartGym UDP 5005" dir=in action=allow protocol=UDP localport=5005
   netsh advfirewall firewall add rule name="SmartGym UDP 6001" dir=in action=allow protocol=UDP localport=6001
   ```
   Each line should answer **Ok.** (without administrator rights it says *requires elevation*).

**Every demo (no internet needed):**
1. Power the ESP32 (USB power bank). The LED gives short blinks: it is waiting for the laptop.
2. On the laptop, connect to WiFi **SmartGym-ESP32**, password **smartgym123**.
   When Windows asks, choose **Private network** (or "Allow devices to find this PC").
3. Open **`5_Unity_App/SmartGym.exe`** (the Unity avatar, no Unity install needed). If Windows Firewall asks, tick both boxes and **Allow**.
4. Within a few seconds the ESP32 finds the server and calibrates (LED):
   - fast blink 3 s: get into position, **stand straight**
   - solid: keep still while it measures
   - LED off = **ready, start squatting**
5. The avatar copies every squat live and flashes **green** (correct) or **red** (wrong).
   Every rep is saved in MySQL (Workbench: `localhost`, port **3307**, user `root`, password from `.env`).

The start order does not matter: the ESP32 keeps looking until the server is up, and finds it again
if the laptop reconnects. To recalibrate, press **BOOT** on the ESP32 (not EN): it recalibrates in
about 4 seconds and keeps the WiFi connection. EN restarts the ESP32, so the laptop has to rejoin
SmartGym-ESP32 first, which takes longer.

| LED | Meaning |
|---|---|
| Short blinks, repeating | Waiting for the laptop to join SmartGym-ESP32 / for the server |
| Fast blink | Countdown, get into position |
| Solid | Keep still, measuring |
| Off | Ready |

**If nothing happens:** check Docker Desktop shows both containers running (`docker compose ps`),
the laptop is on SmartGym-ESP32, and the network is set to **Private** (Settings → Network & internet →
Wi-Fi → SmartGym-ESP32 → Network profile type → Private). Windows blocks incoming connections on
Public networks.

---

## 1. What's in this package

| Folder | File | What it is |
|---|---|---|
| `1_Database` | `database_setup.sql` | Creates the database from scratch (fresh install) |
| `2_ESP32` | `TwoSensorSquat/TwoSensorSquat.ino` | **Main ESP32 program** (1 or 2 sensors, auto-detected) |
| | `I2C_Scanner/I2C_Scanner.ino` | Checks the sensors are wired (expects 0x68 and 0x69) |
| | `WiFi_Test/WiFi_Test.ino` | Finds out why the ESP32 can't join the hotspot |
| `3_Java_Server` | `src/gymform/*.java` (14 files) | The server + trainer console (Eclipse) |
| | `Dockerfile` | Builds the server image |
| root | `docker-compose.yml`, `.env.example` | MySQL + server in Docker |
| `5_Unity_App` | `SmartGym.exe` + files | Ready-to-run Unity avatar for Windows |
| `web` | `smartgym-serial.js`, `patch_web_build.py` | USB support added to each web build |
| `docs` | Unity WebGL build | Web demo on GitHub Pages (test sliders, no sensors) |
| `4_Unity_Scripts` | `AvatarController.cs` | Moves the avatar, green/red flash, on-screen stats |

---

## 2. Hardware wiring

### 2.1 ESP32 on the breadboard
- ESP32 pressed into the breadboard on **rows 1–15**, USB end at row 1
- Left pin row (3V3 … D23) in **column b**, right pin row (VIN … EN) in **column j**
- **Column a** stays free next to the pins: **a1 = 3V3, a2 = GND, a11 = D21, a14 = D22**

### 2.2 Jumpers (male-to-male)

| From | To | Purpose |
|---|---|---|
| a1 (3V3) | **+ rail** (left, red line) | Power for the sensors |
| a2 (GND) | **− rail** (left, blue line) | Ground |
| a11 (D21) | **20a** | Row 20 = **SDA bus** |
| a14 (D22) | **25a** | Row 25 = **SCL bus** |

### 2.3 Sensors

| Sensor pin | Thigh sensor (0x68) | Back sensor (0x69) |
|---|---|---|
| VCC | + rail | + rail |
| GND | − rail | − rail |
| SDA | **20b** | **20c** |
| SCL | **25b** | **25c** |
| AD0 | − rail (or leave empty) | **+ rail** ← gives address 0x69 |
| XDA, XCL, INT | empty | empty |

### 2.4 Long wires
Each sensor pin gets its own long wire made of male-to-female jumpers plugged into each other:

```
sensor pin ─[F wire1 M]─[F wire2 M]─[F wire3 M]─► breadboard hole
```
- **Thigh:** 2 pieces per pin (~40 cm) · **Back:** 3 pieces per pin (~60 cm)
- Tape every joint, then tape the 5 wires into one bundle every 10–15 cm
- A female-to-female + male-to-male pair can replace one male-to-female piece

### 2.5 Wearing it
| Part | Where | How |
|---|---|---|
| Thigh sensor | Front of the thigh, **midway** between hip and knee | Taped flat on a stiff card, strap **over the board**, pins pointing down |
| Back sensor | On the spine, **between the shoulder blades** | Taped flat on a stiff card, chest strap under the armpits |
| ESP32 + breadboard + power bank | Belt / pouch at the **back of the waist** | Breadboard stuck on stiff card |

- Wear **tight clothes** so straps don't slide
- Tape the wire bundles to your clothes and leave a **slack loop at the hip**
- The sensors must not wobble: if it works when held tightly in your hand but not on the body, the mount is too loose

---

## 3. Software setup (once)

### 3.1 MySQL (Workbench)
- **New install:** open `database_setup.sql`, paste into a query tab, click ⚡
- Check: `SELECT * FROM gymform.users;` shows **Demo User**

### 3.2 Java server (Eclipse)
1. In your project: right-click **src → New → Package → `gymform`**
2. Copy all 14 files from `3_Java_Server/src/gymform/` **into that package** (Ctrl+C in Explorer → click the package → Ctrl+V)
3. Add **MySQL Connector/J** jar: right-click project → Build Path → Add External Archives
4. Open `Config.java` → set `DB_PASSWORD` to your MySQL root password

### 3.3 Unity
1. Drag `AvatarController.cs` into **Assets**
2. Select **Y Bot** → Avatar Controller component:
   - **Use Test Slider:** unticked (for real use)
   - **Arm Style:** StraightForward
   - **Head Follow:** 0
   - **UI** slots: drag RepsText, AccuracyText, StatusText, AngleText
   - **Back Text** (optional): add a 5th TextMeshPro text "Back lean: --" and drag it here
3. Edit → Project Settings → Player → **Run In Background ✓**

### 3.4 ESP32 (Arduino IDE)
1. Board: **DOIT ESP32 DEVKIT V1**, Port: your COM port
2. Upload `I2C_Scanner.ino` → must show **0x68 and 0x69**
3. Open `TwoSensorSquat.ino` and upload it. Nothing to fill in: with `OWN_WIFI = true` the ESP32
   makes its own WiFi (**SmartGym-ESP32** / `smartgym123`) and finds the server automatically.
   To use a phone hotspot instead, set `OWN_WIFI = false` and fill in `ssid` and `pass` (2.4 GHz);
   the server is still found automatically.

---

## 4. Running it (every time, in this order)

1. Laptop connected to WiFi **SmartGym-ESP32** (or the same hotspot as the ESP32 if `OWN_WIFI = false`)
2. **MySQL** running (services.msc → MySQL80)
3. **Eclipse → ServerMain.java → Run As → Java Application**
   ```
   [DB] Connected to MySQL ...
   [RMI] TrainerService bound ...
   [UDP] Listening for live angles on port 5005
   [TCP] Waiting for wearables on port 6000
   ```
4. **Unity → Play** (Game view, Play Maximized for demos)
5. ESP32 on the **power bank**, sensors strapped on
6. **Strap both sensors in their final positions → press EN** (or unplug/replug the power bank)
   - LED slow blink = connecting to WiFi
   - fast blink 3 s, then solid: stand straight, chest up, stay completely still (sets 0°)
   - LED off · "Ready! Start squatting."
   - Don't touch the straps afterwards — if you do, press EN again
7. **Squat!**
8. **Eclipse → TrainerConsole.java → Run As → Java Application** → type `1` for the report

---

## 4b. Run the server with Docker (optional)

Instead of Eclipse + MySQL Workbench, Docker can run **MySQL and the Java server** together.
The ESP32 and Unity stay exactly the same.

```bash
cp .env.example .env              # then edit .env and set your own MYSQL_ROOT_PASSWORD
docker compose up --build         # first run creates the gymform database automatically
```

| Port on the laptop | Used by |
|---|---|
| 6000/tcp, 5005/udp | ESP32 (finds the laptop automatically) |
| UDP 6001 | server → Unity on the laptop (`host.docker.internal`) |
| 6002/tcp | server → web browsers (WebSocket, the GitHub Pages avatar) |
| 1099, 1100 | RMI trainer console |
| 3307 | MySQL (connect Workbench to `localhost:3307` to browse the tables) |

Trainer console inside the container:
```bash
docker compose exec server java -cp "classes:lib/*" gymform.TrainerConsole
```

Stop with `docker compose down` (data kept) or `docker compose down -v` (data deleted).
Notes: on Windows use Docker Desktop and allow it through the firewall; inside Docker
the `device_ip` column shows Docker's gateway address instead of the ESP32's IP.

---

## 4c. Web demo (GitHub Pages) - works with the hardware on any computer

Open **https://eersakiraht.github.io/smart-gym-form-correction/** in **Chrome or Edge** on a computer.

**Any computer, with the hardware (no server, no WiFi, no firewall):**
1. Plug the ESP32 into the computer with the USB cable (Windows installs the CP210x driver by itself;
   if no port appears, install the *CP210x USB to UART* driver from Silicon Labs).
2. Click **Connect sensor (USB)** at the top right and pick the port (CP210x / USB serial).
3. Press **BOOT** on the ESP32, stand still for the 3-second countdown, then squat.
   The avatar moves live and flashes green or red. (Reps are not saved to MySQL in this mode.)

**On the laptop running the Docker server:** the page also connects to the server by itself
(WebSocket, port 6002), so it moves even without the USB cable; reps are saved to MySQL as usual.

**No hardware:** the page uses **test mode**: on-screen sliders and *Good squat / Half squat / Leaning*
buttons, judged with the same rules (thigh ≥ 80°, back ≤ 45°).

Firefox, Safari and phones can't read USB (no Web Serial), so they only get test mode.

To rebuild it: put `4_Unity_Scripts/Plugins/WebGL/SmartGymSocket.jslib` in the Unity project at
`Assets/Plugins/WebGL/`, then **File → Build Profiles → Web → Switch Profile** → Player Settings →
Publishing Settings → **Compression Format: Disabled** → **Build**. Copy the build into `docs/` and run
`python web/patch_web_build.py docs/index.html` (adds the USB button).

---

## 5. How a rep is judged

| Result | When | Unity shows |
|---|---|---|
| ✅ CORRECT | thigh ≥ `GOOD_DEPTH` **and** back ≤ `MAX_LEAN` | Green flash, "CORRECT (depth 88°, back 32°)" |
| ❌ WRONG – DEPTH | thigh < `GOOD_DEPTH` | Red flash, "WRONG - go deeper" |
| ❌ WRONG – LEAN | back > `MAX_LEAN` | Red flash, "WRONG - keep your chest up" |
| ❌ WRONG – BOTH | both of the above | Red flash, "WRONG - go deeper and keep your chest up" |

A rep **starts** when the thigh passes `START_ANGLE` and **ends** when it comes back below `END_ANGLE`.

---

## 6. Tuning (TUNING block at the top of `TwoSensorSquat.ino`)

| Setting | Default | What to do |
|---|---|---|
| `DEPTH_SCALE` | 1.8 | Makes a proper parallel squat read about 90°. If correct squats show red, raise it a little; if half squats show green, lower it. |
| `BACK_SCALE` | 1.0 | Usually leave at 1.0 |
| `GOOD_DEPTH` | 80 | Lower it if your proper squats get marked WRONG |
| `MAX_LEAN` | 45 | Normal squats lean 30–45°. Raise to 50 if good squats get flagged |
| `START_ANGLE` / `END_ANGLE` | 40 / 25 | If reps never finish (no green/red), raise to 50 / 35 |

### Hand test (no body needed)
1. Hold thigh sensor in the right hand, back sensor in the left, both **upright, pins down**
2. Press EN and hold both sensors upright until "Ready!"
3. Tilt and bring back upright:

| Test | Right hand (thigh) | Left hand (back) | Expected |
|---|---|---|---|
| Good squat | 90° | ~30° | CORRECT (green) |
| Half squat | ~45° | ~15° | WRONG – go deeper |
| Leaning squat | 90° | ~60° | WRONG – keep your chest up |

4. Press EN again after strapping on

---

## 7. Troubleshooting

| Problem | Fix |
|---|---|
| ESP32 stuck on "Connecting to WiFi…" (only with `OWN_WIFI = false`) | Hotspot on 2.4 GHz (iPhone: Maximise Compatibility), name/password exact, run `WiFi_Test.ino` |
| "Thigh sensor (0x68) not responding!" | Check wiring, run `I2C_Scanner.ino` |
| Scanner shows only 0x68 | Back sensor: AD0 → + rail, SDA → 20c, SCL → 25c |
| Short LED blinks never stop / "not found yet" | Server not running, laptop not on SmartGym-ESP32, or the network is **Public**: set it to **Private** and allow Java / Docker Desktop in Windows Firewall |
| Unity says "ESP32: no data" | Check the server is receiving (Eclipse console or `docker compose logs server`); laptop on SmartGym-ESP32; restart Unity |
| Avatar squats while you are standing | Calibration happened in a different pose: strap sensors in place first, then press EN and stand still during the countdown |
| Avatar moves but never flashes green/red | Standing angle is above `END_ANGLE` → recalibrate standing still, or raise START/END angles |
| Proper squat reads only ~50° | Sensor not held firmly → stiff card + strap over the board; then set `DEPTH_SCALE` |
| "Access denied for user 'root'" | Wrong `DB_PASSWORD` in `Config.java` |
| "Unknown column 'reason'" | Run `update_existing_database.sql` |
| "Address already in use" | An old ServerMain is still running → stop all consoles in Eclipse |

---

## 9. Credits
- "Low Poly Gym Set" by vnbp (itch.io), CC BY 4.0
- Y Bot character: Mixamo (Adobe)
