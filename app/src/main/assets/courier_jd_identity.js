(function () {
  'use strict';
  if (window.__jmdxCampusJd) return;
  if (location.hostname !== 'convenient-h5.jd.com') return;

  var state = {
    code: '',
    capturedAt: 0,
    error: ''
  };

  function clean(value) {
    return String(value == null ? '' : value).replace(/\s+/g, ' ').trim();
  }

  function findIdentity(value, depth) {
    if (depth > 8 || value == null) return '';
    if (typeof value === 'string') {
      var text = clean(value);
      return /^[A-Za-z0-9]{6,40}$/.test(text) ? text : '';
    }
    if (Array.isArray(value)) {
      for (var i = 0; i < value.length; i++) {
        var arrayCode = findIdentity(value[i], depth + 1);
        if (arrayCode) return arrayCode;
      }
      return '';
    }
    if (typeof value !== 'object') return '';

    var preferred = ['identityCode', 'identity_code', 'code'];
    for (var p = 0; p < preferred.length; p++) {
      if (!Object.prototype.hasOwnProperty.call(value, preferred[p])) continue;
      var preferredCode = findIdentity(value[preferred[p]], depth + 1);
      if (preferredCode) return preferredCode;
    }
    for (var key in value) {
      if (!Object.prototype.hasOwnProperty.call(value, key)) continue;
      var nestedCode = findIdentity(value[key], depth + 1);
      if (nestedCode) return nestedCode;
    }
    return '';
  }

  function isIdentityApi(url) {
    try {
      var parsed = new URL(String(url || ''), location.href);
      return parsed.host === 'lop-proxy.jd.com' && parsed.pathname === '/generateIdentityCode';
    } catch (error) {
      return false;
    }
  }

  function captureText(text) {
    try {
      var payload = JSON.parse(text);
      var code = findIdentity(payload, 0);
      if (code) {
        state.code = code;
        state.capturedAt = Date.now();
        state.error = '';
      }
    } catch (error) {
      state.error = 'identity response parse failed';
    }
  }

  var originalOpen = XMLHttpRequest.prototype.open;
  XMLHttpRequest.prototype.open = function (method, url) {
    this.__jmdxJdUrl = String(url || '');
    return originalOpen.apply(this, arguments);
  };

  var originalSend = XMLHttpRequest.prototype.send;
  XMLHttpRequest.prototype.send = function () {
    var xhr = this;
    if (!xhr.__jmdxJdBound) {
      xhr.__jmdxJdBound = true;
      xhr.addEventListener('loadend', function () {
        try {
          var url = xhr.responseURL || xhr.__jmdxJdUrl || '';
          if (!isIdentityApi(url) || xhr.status < 200 || xhr.status >= 300) return;
          if (xhr.responseType === 'json') {
            var code = findIdentity(xhr.response, 0);
            if (code) {
              state.code = code;
              state.capturedAt = Date.now();
              state.error = '';
            }
          } else if (!xhr.responseType || xhr.responseType === 'text') {
            captureText(xhr.responseText);
          }
        } catch (error) {
          state.error = 'xhr capture failed';
        }
      });
    }
    return originalSend.apply(this, arguments);
  };

  function refresh() {
    var exact = document.querySelector('.refresh');
    if (exact && typeof exact.click === 'function') {
      exact.click();
      return true;
    }
    var controls = document.querySelectorAll('button,a,div,span');
    for (var i = 0; i < controls.length; i++) {
      var text = clean(controls[i].textContent);
      if (text === '刷新' || text === '重新获取' || text === '刷新身份码') {
        if (typeof controls[i].click === 'function') {
          controls[i].click();
          return true;
        }
      }
    }
    return false;
  }

  function snapshot() {
    var body = clean(document.body ? document.body.innerText : '').slice(0, 1600);
    var login = /登录|手机号|验证码|扫码登录/.test(body) && !state.code;
    return JSON.stringify({
      code: state.code,
      capturedAt: state.capturedAt,
      error: state.error,
      login: login,
      title: document.title,
      url: location.href,
      body: body
    });
  }

  window.__jmdxCampusJd = {
    snapshot: snapshot,
    refresh: refresh
  };
  console.info('__JMDX_JD_IDENTITY__:ready');
})();
