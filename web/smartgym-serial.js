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

  // one-line box in the footer bar, under the Unity window (never covers the game)
  var box = document.createElement('div');
  box.style.cssText = 'display:flex;align-items:center;gap:10px;background:#f5f5f0;border:1px solid #cfcfc8;' +
    'border-radius:0;padding:4px 8px;font:13px Arial,sans-serif;white-space:nowrap';
  var btn = document.createElement('button');
  btn.textContent = 'Connect sensor (USB)';
  btn.style.cssText = 'font:600 13px Arial,sans-serif;padding:5px 12px;border-radius:0;border:1px solid #000;' +
    'background:#000;color:#fff;cursor:pointer';
  var status = document.createElement('span');
  status.style.cssText = 'color:#333';
  status.textContent = 'No sensor - sliders active';
  box.appendChild(btn); box.appendChild(status);

  var footer = document.getElementById('unity-footer');
  if (footer) {
    box.style.position = 'absolute';
    box.style.left = '50%';
    box.style.top = '3px';
    box.style.transform = 'translateX(-50%)';
    footer.appendChild(box);
  } else {
    box.style.position = 'fixed';
    box.style.bottom = '12px';
    box.style.left = '50%';
    box.style.transform = 'translateX(-50%)';
    document.body.appendChild(box);
  }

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
