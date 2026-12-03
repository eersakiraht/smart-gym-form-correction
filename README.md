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

## 1. What's in this package

| Folder | File | What it is |
|---|---|---|
| `1_Database` | `database_setup.sql` | Creates the database from scratch (fresh install) |
| | `update_existing_database.sql` | Only if you already created `gymform` earlier: adds the `reason` column |
| `2_ESP32` | `TwoSensorSquat/TwoSensorSquat.ino` | **Main ESP32 program** (1 or 2 sensors, auto-detected) |
| | `I2C_Scanner/I2C_Scanner.ino` | Checks the sensors are wired (expects 0x68 and 0x69) |
| | `WiFi_Test/WiFi_Test.ino` | Finds out why the ESP32 can't join the hotspot |
| `3_Java_Server` | `src/gymform/*.java` (14 files) | The server + trainer console (Eclipse) |
| | `Dockerfile` | Builds the server image |
| root | `docker-compose.yml`, `.env.example` | MySQL + server in Docker |
| `docs` | Unity WebGL build | Web demo on GitHub Pages (test sliders, no sensors) |
| `4_Unity_Scripts` | `AvatarController.cs` | Moves the avatar, green/red flash, on-screen stats |
| | `MullionGenerator.cs` | Optional: adds frame bars to the glass wall |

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
- **Already have `gymform` from before:** run `update_existing_database.sql` instead
- Check: `SELECT * FROM gymform.users;` shows **Tharika**

### 3.2 Java server (Eclipse)
1. In your project: right-click **src → New → Package → `gymform`**
2. Copy all 14 files from `3_Java_Server/src/gymform/` **into that package** (Ctrl+C in Explorer → click the package → Ctrl+V)
   - The package must be called exactly `gymform`, **not** `gymform.gymform`
3. Add **MySQL Connector/J** jar: right-click project → Build Path → Add External Archives
4. Open `Config.java` → set `DB_PASSWORD` to your MySQL root password

### 3.3 Unity
1. Drag `AvatarController.cs` into **Assets** (replace the old one)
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
3. Open `TwoSensorSquat.ino`, fill in:
   - `ssid`, `pass` (phone hotspot, **2.4 GHz**)
   - `LAPTOP_IP` (from `ipconfig`, Wi-Fi IPv4)
4. Upload

---

## 4. Running it (every time, in this order)

1. **Phone hotspot ON**, laptop connected to it (`ipconfig` → IP still matches `LAPTOP_IP`?)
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
6. **Strap both sensors in their final positions → press EN** (or unplug/replug the power bank), with a chair behind you
   - LED slow blink = connecting to WiFi
   - **STEP 1** – fast blink 5 s, then solid: stand straight, chest up, stay completely still (sets 0°)
   - **STEP 2** – fast blink 5 s, then solid: **sit on the chair, thighs parallel to the floor**, back straight, stay still (sets 90°)
   - Serial Monitor shows `Parallel raw = 61.0 -> DEPTH_SCALE = 1.48` (measured for you every time)
   - **STEP 3** – fast blink 5 s: stand up · "Ready! Start squatting."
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
| 6000/tcp, 5005/udp | ESP32 (send to the laptop's Wi-Fi IP as usual) |
| UDP 6001 | server → Unity on the laptop (`host.docker.internal`) |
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

## 4c. Web demo (GitHub Pages)

The Unity scene also runs in a browser at **https://eersakiraht.github.io/smart-gym-form-correction/**.
Browsers can't receive UDP, so the web version always uses **test mode**: on-screen sliders for the
thigh and back angles plus *Good squat / Half squat / Leaning* buttons. Reps are judged in the browser
with the same rules as the ESP32 (thigh ≥ 80°, back ≤ 45°) and flash green or red.

To rebuild it: Unity → **File → Build Profiles → Web → Switch Platform** → Player Settings →
Publishing Settings → **Compression Format: Disabled** → **Build** into the `docs` folder.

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
| `DEPTH_SCALE` | auto | Measured at startup by the chair step (`90 ÷ raw reading on the chair`). The 1.8 in the code is only a fallback if the chair step looks wrong. |
| `BACK_SCALE` | 1.0 | Usually leave at 1.0 |
| `GOOD_DEPTH` | 80 | Lower it if your proper squats get marked WRONG |
| `MAX_LEAN` | 45 | Normal squats lean 30–45°. Raise to 50 if good squats get flagged |
| `START_ANGLE` / `END_ANGLE` | 40 / 25 | If reps never finish (no green/red), raise to 50 / 35 |

### Hand test (no body needed)
1. Hold thigh sensor in the right hand, back sensor in the left, both **upright, pins down**
2. Press EN: hold both upright for STEP 1, tilt the right hand to 90° (flat) for STEP 2, back upright for STEP 3
3. Tilt and bring back upright:

| Test | Right hand (thigh) | Left hand (back) | Expected |
|---|---|---|---|
| Good squat | 90° | ~30° | CORRECT (green) |
| Half squat | ~45° | ~15° | WRONG – go deeper |
| Leaning squat | 90° | ~60° | WRONG – keep your chest up |

4. Press EN again (with the chair step) before strapping on

---

## 7. Troubleshooting

| Problem | Fix |
|---|---|
| ESP32 stuck on "Connecting to WiFi…" | Hotspot on 2.4 GHz (iPhone: Maximise Compatibility), name/password exact, run `WiFi_Test.ino` |
| "Thigh sensor (0x68) not responding!" | Check wiring, run `I2C_Scanner.ino` |
| Scanner shows only 0x68 | Back sensor: AD0 → + rail, SDA → 20c, SCL → 25c |
| "(TCP not connected - is ServerMain running?)" | Start ServerMain **before** pressing EN; check `LAPTOP_IP`; network profile **Private**; allow Java in Windows Firewall |
| Unity says "ESP32: no data" | Check Eclipse is receiving; restart Play; laptop IP correct |
| Avatar squats while you are standing | Calibration happened in a different pose: strap sensors in place first, then press EN and stand still during the countdown |
| Avatar moves but never flashes green/red | Standing angle is above `END_ANGLE` → recalibrate standing still, or raise START/END angles |
| Proper squat reads only ~50° | Sensor not held firmly → stiff card + strap over the board; then set `DEPTH_SCALE` |
| "Access denied for user 'root'" | Wrong `DB_PASSWORD` in `Config.java` |
| "Unknown column 'reason'" | Run `update_existing_database.sql` |
| "Address already in use" | An old ServerMain is still running → stop all consoles in Eclipse |
| Eclipse shows red errors on all files | Package is `gymform.gymform` → delete it, recreate `gymform`, copy the files again |

---

## 8. Unit 4 mapping

| Unit 4 topic | Where in the project |
|---|---|
| 4.1 Socket programming | ESP32 ↔ Java over WiFi sockets |
| 4.2 InetAddress | `ServerMain` (laptop name/IP), `ClientHandler` (logs each ESP32's IP) |
| 4.3 TCP and UDP | UDP for live angles (speed), TCP for rep results (reliability) — `UdpAngleReceiver`, `TcpServer`, `UnityBridge` |
| 4.4 ServerSocket / Socket | `TcpServer` accepts wearables |
| 4.5 Multi-threaded servers | Fixed thread pool (`ExecutorService`, 5 threads) |
| 4.6 Multiple clients | One `ClientHandler` per connected wearable |
| 4.7 RMI server & client | `TrainerService` (interface), `TrainerServiceImpl`, `TrainerConsole` |
| 4.8 RMI registry | `LocateRegistry.createRegistry(1099)` in `ServerMain` |
| 4.9 RMI & serialization | `RepResult`, `WorkoutReport` implement `Serializable` |
| 4.10–4.12 JDBC | `RepDAO`: `DriverManager`, `PreparedStatement`, generated keys, aggregate queries |
| Data structures | `CircularBuffer` (custom ring buffer), `HashMap` (device → session), `Stack` (undo last rep), `PriorityQueue` (worst reps) |

---

## 9. Credits
- "Low Poly Gym Set" by vnbp (itch.io), CC BY 4.0
- Y Bot character: Mixamo (Adobe)
- POLYGON Sampler Pack: Synty Studios
