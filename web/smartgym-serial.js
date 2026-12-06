// smartgym-serial.js - lets anyone run the GitHub Pages avatar with the real hardware.
// Plug the ESP32 into the computer with USB, click "Connect sensor (USB)" and pick the port.
// Works in Chrome and Edge on a computer (Web Serial). No server, WiFi or firewall needed.
(function () {
  // page colours: lighter grey background, light footer so it stays readable
  var css = document.createElement('style');
  css.textContent = 'body{background:#5a5a5a}' +
    '#unity-build-title{color:#f2f2f2}' +
    '#unity-logo-title-footer{filter:invert(1)}';
  document.head.appendChild(css);

  // one-line box at the top right, in the gap above the Unity window (never covers the game)
  var box = document.createElement('div');
  box.style.cssText = 'position:fixed;z-index:10;display:flex;align-items:center;gap:10px;background:#f5f5f0;' +
    'border:1px solid #cfcfc8;border-radius:0;padding:2px 6px;font:12.5px Arial,sans-serif;white-space:nowrap';
  var btn = document.createElement('button');
  btn.textContent = 'Connect sensor (USB)';
  // same grey as the test-mode squat buttons inside Unity
  btn.style.cssText = 'font:13px Arial,sans-serif;padding:3px 10px;border-radius:0;border:1px solid #2f2e2d;' +
    'background:linear-gradient(#4a4847,#636261);color:#ececec;cursor:pointer';
  var status = document.createElement('span');
  status.style.cssText = 'color:#333';
  status.textContent = 'No sensor - sliders active';
  box.appendChild(btn); box.appendChild(status);
  document.body.appendChild(box);

  function place() {
    var game = document.getElementById('unity-canvas') || document.getElementById('unity-container');
    var gap = 5, w = box.offsetWidth, h = box.offsetHeight;
    if (!game) { box.style.top = gap + 'px'; box.style.right = gap + 'px'; return; }
    var r = game.getBoundingClientRect();
    box.style.right = 'auto';
    if (r.top - h - gap >= 2) {                                     // room above the game
      box.style.top = (r.top - h - gap) + 'px';
      box.style.left = Math.max(gap, r.right - w) + 'px';
    } else if (window.innerWidth - r.right - gap >= w + gap) {        // room to the right of it
      box.style.top = r.top + 'px';
      box.style.left = (r.right + gap) + 'px';
    } else {                                                          // otherwise just below it
      box.style.top = (r.bottom + gap + 40) + 'px';
      box.style.left = Math.max(gap, r.right - w) + 'px';
    }
  }
  window.addEventListener('resize', place);
  setInterval(place, 500);                                            // follows the game as it loads
  place();

  var port = null, reader = null;

  function toUnity(method, value) {
    if (window.smartGymUnity && window.smartGymAvatar)
      window.smartGymUnity.SendMessage(window.smartGymAvatar, method, value);
  }

  function disconnected(text) {
    toUnity('OnSerialStatus', 'closed');
    btn.textContent = 'Connect sensor (USB)';
    status.textContent = text;
    port = null; reader = null;
  }

  async function connect() {
    if (!('serial' in navigator)) {
      status.textContent = 'Use Chrome or Edge for USB';
      return;
    }
    if (!window.smartGymUnity) { status.textContent = 'Avatar still loading'; return; }
    try {
      port = await navigator.serial.requestPort();
      await port.open({ baudRate: 115200 });
    } catch (e) {
      status.textContent = 'Pick the CP210x port';
      port = null; return;
    }
    toUnity('OnSerialStatus', 'open');
    btn.textContent = 'Disconnect sensor';
    status.textContent = 'Connected - press BOOT';
    var decoder = new TextDecoderStream();
    port.readable.pipeTo(decoder.writable).catch(function () {});
    reader = decoder.readable.getReader();
    var buf = '';
    try {
      while (true) {
        var r = await reader.read();
        if (r.done) break;
        buf += r.value;
        var lines = buf.split('\n');
        buf = lines.pop();
        for (var i = 0; i < lines.length; i++) {
          var line = lines[i].trim();
          if (line.indexOf('ANGLE|') === 0 || line.indexOf('REP|') === 0) toUnity('OnSerialMessage', line);
        }
      }
    } catch (e) { /* unplugged */ }
    disconnected('Sensor disconnected');
  }

  async function disconnect() {
    try { if (reader) await reader.cancel(); } catch (e) {}
    try { if (port) await port.close(); } catch (e) {}
    disconnected('Sensor disconnected');
  }

  btn.onclick = function () { if (port) disconnect(); else connect(); };
})();
