// Put this file in your Unity project at: Assets/Plugins/WebGL/SmartGymSocket.jslib
// Lets the web build receive live data from the Java server through a WebSocket
// (browsers cannot receive UDP). Reconnects every 2 seconds if the server is not up.
// It also tells the page's USB script (docs/smartgym-serial.js) which object is the avatar.
mergeInto(LibraryManager.library, {
  SmartGymConnect: function (urlPtr, objPtr) {
    var url = UTF8ToString(urlPtr);
    var obj = UTF8ToString(objPtr);
    window.smartGymAvatar = obj;          // lets smartgym-serial.js (USB) find the avatar
    function send(method, value) {
      if (typeof Module !== 'undefined' && Module.SendMessage) Module.SendMessage(obj, method, value);
      else if (typeof SendMessage === 'function') SendMessage(obj, method, value);
    }
    function open() {
      var ws;
      try { ws = new WebSocket(url); } catch (e) { setTimeout(open, 2000); return; }
      ws.onopen = function () { send('OnSocketStatus', 'open'); };
      ws.onmessage = function (e) { send('OnSocketMessage', String(e.data)); };
      ws.onclose = function () { send('OnSocketStatus', 'closed'); setTimeout(open, 2000); };
      ws.onerror = function () { try { ws.close(); } catch (e) {} };
    }
    open();
  }
});
