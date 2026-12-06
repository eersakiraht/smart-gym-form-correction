// smartgym-serial.js - lets anyone run the GitHub Pages avatar with the real hardware.
// Plug the ESP32 into the computer with USB, click "Connect sensor (USB)" and pick the port.
// Works in Chrome and Edge on a computer (Web Serial). No server, WiFi or firewall needed.
(function () {
  // page colours: dark background, light footer so it stays readable
  var css = document.createElement('style');
  css.textContent = 'body{background:#383838}' +
    '#unity-build-title{color:#f2f2f2}' +
    '#unity-logo-title-footer{filter:invert(1)}';
  document.head.appendChild(css);

  var box = document.createElement('div');
  box.style.cssText = 'position:fixed;top:12px;right:12px;z-index:10;font:14px Arial,sans-serif;' +
    'background:rgba(255,255,255,.95);border:1px solid #9aa7b8;border-radius:0;padding:10px 12px;max-width:260px';
  var btn = document.createElement('button');
  btn.textContent = 'Connect sensor (USB)';
  btn.style.cssText = 'font:600 14px Arial,sans-serif;padding:8px 12px;border-radius:0;border:1px solid #000;' +
    'background:#000;color:#fff;cursor:pointer;width:100%';
  var status = document.createElement('div');
  status.style.cssText = 'margin-top:6px;color:#333;font-size:12.5px';
  status.textContent = 'No sensor: use the sliders, or plug in the ESP32.';
  box.appendChild(btn); box.appendChild(status);
  document.body.appendChild(box);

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
      status.textContent = 'This browser cannot read USB. Open the page in Chrome or Edge on a computer.';
      return;
    }
    if (!window.smartGymUnity) { status.textContent = 'Wait for the avatar to finish loading, then try again.'; return; }
    try {
      port = await navigator.serial.requestPort();
      await port.open({ baudRate: 115200 });
    } catch (e) {
      status.textContent = 'No port chosen. Plug in the ESP32 and pick its port (CP210x / USB serial).';
      port = null; return;
    }
    toUnity('OnSerialStatus', 'open');
    btn.textContent = 'Disconnect sensor';
    status.textContent = 'Connected. Press BOOT on the ESP32 to calibrate, stand still, then squat.';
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
    disconnected('Sensor disconnected. Click to connect again.');
  }

  async function disconnect() {
    try { if (reader) await reader.cancel(); } catch (e) {}
    try { if (port) await port.close(); } catch (e) {}
    disconnected('Sensor disconnected.');
  }

  btn.onclick = function () { if (port) disconnect(); else connect(); };
})();
