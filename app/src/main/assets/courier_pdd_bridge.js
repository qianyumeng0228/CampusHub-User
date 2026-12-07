(function () {
  'use strict';
  if (window.__jmdxCampusPdd) return;
  if (location.hostname !== 'm.pinduoduo.net') return;

  var state = {
    identity: '',
    expireAt: 0,
    capturedAt: 0,
    source: '',
    lastError: ''
  };

  function clean(value) {
    return String(value == null ? '' : value).replace(/\s+/g, ' ').trim();
  }

  function route(input) {
    try {
      var target = new URL(String(input), location.href);
      if (target.origin !== 'https://api.pinduoduo.com' || target.username || target.password ||
          !target.pathname.startsWith('/api/')) {
        return input;
      }
      // The official page already exposes this first-party proxy. Keeping the
      // request on m.pinduoduo.net preserves the H5 login cookie and lets the
      // official bundle generate its own anti-content.
      return location.origin + '/proxy/api' + target.pathname + target.search + target.hash;
    } catch (error) {
      return input;
    }
  }

  function isIdentityApi(url) {
    return String(url || '').indexOf('generate_identification_code') >= 0;
  }

  function findCode(value, depth) {
    if (depth > 9 || value == null) return '';
    if (typeof value === 'string') {
      var text = clean(value);
      return /^dd[0-9]{18,40}$/i.test(text) ? text : '';
    }
    if (Array.isArray(value)) {
      for (var i = 0; i < value.length; i++) {
        var arrayCode = findCode(value[i], depth + 1);
        if (arrayCode) return arrayCode;
      }
      return '';
    }
    if (typeof value !== 'object') return '';

    var preferred = ['identification_code', 'identity_code', 'identityCode', 'id_code', 'code'];
    for (var p = 0; p < preferred.length; p++) {
      if (Object.prototype.hasOwnProperty.call(value, preferred[p])) {
        var preferredCode = findCode(value[preferred[p]], depth + 1);
        if (preferredCode) return preferredCode;
      }
    }
    for (var key in value) {
      if (!Object.prototype.hasOwnProperty.call(value, key)) continue;
      var nestedCode = findCode(value[key], depth + 1);
      if (nestedCode) return nestedCode;
    }
    return '';
  }

  function findExpire(value, depth) {
    if (depth > 9 || value == null) return 0;
    if (Array.isArray(value)) {
      for (var i = 0; i < value.length; i++) {
        var arrayExpire = findExpire(value[i], depth + 1);
        if (arrayExpire) return arrayExpire;
      }
      return 0;
    }
    if (typeof value !== 'object') return 0;

    var keys = ['expire_mills', 'expire_ms', 'expire_time', 'expireTime', 'expires_in', 'expireAt'];
    for (var k = 0; k < keys.length; k++) {
      if (!Object.prototype.hasOwnProperty.call(value, keys[k])) continue;
      var raw = Number(value[keys[k]]);
      if (!isFinite(raw) || raw <= 0) continue;
      // PDD returns a duration in milliseconds (normally 600000), while some
      // versions may return an absolute epoch timestamp.
      return raw > 1000000000000 ? raw : Date.now() + raw;
    }
    for (var key in value) {
      if (!Object.prototype.hasOwnProperty.call(value, key)) continue;
      var nestedExpire = findExpire(value[key], depth + 1);
      if (nestedExpire) return nestedExpire;
    }
    return 0;
  }

  function captureJson(payload, source) {
    var code = findCode(payload, 0);
    if (!code) return false;
    var expire = findExpire(payload, 0);
    state.identity = code;
    state.expireAt = expire || (Date.now() + 10 * 60 * 1000);
    state.capturedAt = Date.now();
    state.source = source || 'official';
    state.lastError = '';
    return true;
  }

  function captureResponse(url, text) {
    if (!isIdentityApi(url)) return;
    try {
      captureJson(JSON.parse(text), 'xhr');
    } catch (error) {
      state.lastError = 'identity response parse failed';
    }
  }

  function domIdentity() {
    var selectors = [
      '.identification-code-content-code',
      '[class*="identification-code-content-code"]',
      '[class*="identification-code"] [class*="code"]'
    ];
    for (var s = 0; s < selectors.length; s++) {
      var nodes = document.querySelectorAll(selectors[s]);
      for (var i = 0; i < nodes.length; i++) {
        var text = clean(nodes[i].textContent);
        var match = text.match(/dd[0-9]{18,40}/i);
        if (match) return match[0];
      }
    }
    var bodyText = clean(document.body ? document.body.textContent : '');
    var bodyMatch = bodyText.match(/dd[0-9]{18,40}/i);
    return bodyMatch ? bodyMatch[0] : '';
  }

  function firstText(root, selectors) {
    if (!root) return '';
    for (var i = 0; i < selectors.length; i++) {
      var node = root.querySelector(selectors[i]);
      var text = node ? clean(node.textContent) : '';
      if (text) return text;
    }
    return '';
  }

  function parcelStatus(text, code) {
    if (/已取件|已取出|已领取|已完成|已签收|已收货/.test(text)) return 'PICKED';
    if (code) return 'AWAITING';
    if (/在途|运输|派送|待派送|已发货|待发货|待出库|揽收/.test(text)) return 'TRANSIT';
    return 'TRANSIT';
  }

  function readParcels() {
    var out = [];
    var seen = Object.create(null);
    var nodes = document.querySelectorAll('.package-code-value, [class*="package-code-value"]');

    for (var i = 0; i < nodes.length; i++) {
      var node = nodes[i];
      var code = clean(node.textContent);
      if (!code || code.length > 20 || !/^[A-Za-z0-9-]{3,20}$/.test(code)) continue;

      var root = node.closest('[class*="package-item"]') ||
        node.closest('.package-list-picking') ||
        node.closest('[class*="package-list-wrapper"]') ||
        node.parentElement;
      var station = firstText(root, ['.station-name', '[class*="station-name"]']);
      var title = firstText(root, [
        '.package-desc',
        '[class*="package-desc"]',
        '[class*="package-shipping-name-text"]',
        '[class*="name-container"]'
      ]);
      var text = clean(root && (root.innerText || root.textContent)).slice(0, 600);
      var key = code + '|' + station;
      if (seen[key]) continue;
      seen[key] = true;
      out.push({
        id: 'pdd:' + code + (station ? '|' + station : ''),
        code: code,
        station: station,
        title: title,
        status: parcelStatus(text, code),
        text: text
      });
    }

    // Some package cards render the code outside .package-code-value. Fall back
    // to the official card blocks and a bounded pickup-code regex.
    if (out.length === 0) {
      var blocks = document.querySelectorAll('.package-list-picking, [class*="package-item"]');
      for (var b = 0; b < blocks.length; b++) {
        var block = blocks[b];
        var blockText = clean(block.innerText || block.textContent).slice(0, 800);
        if (!blockText || /暂无包裹|没有包裹/.test(blockText)) continue;
        var match = blockText.match(/(?:取件码|取货码|凭码|取件密码)[:：\s]*([A-Za-z0-9-]{3,16})/);
        if (!match) continue;
        var blockCode = match[1];
        var blockStation = firstText(block, ['.station-name', '[class*="station-name"]']);
        var blockKey = blockCode + '|' + blockStation;
        if (seen[blockKey]) continue;
        seen[blockKey] = true;
        out.push({
          id: 'pdd:' + blockCode + (blockStation ? '|' + blockStation : ''),
          code: blockCode,
          station: blockStation,
          title: firstText(block, ['.package-desc', '[class*="package-desc"]']),
          status: parcelStatus(blockText, blockCode),
          text: blockText
        });
      }
    }

    return out.slice(0, 50);
  }

  function openParcelsTab() {
    if (readParcels().length > 0) return false;
    var bodyText = clean(document.body ? document.body.innerText : '');
    if (/登录|手机号|验证码/.test(bodyText) && !state.identity) return false;
    var walker = document.createTreeWalker(document.body || document.documentElement, NodeFilter.SHOW_TEXT, null);
    var node;
    while ((node = walker.nextNode())) {
      if (clean(node.nodeValue) !== '取快递') continue;
      var parent = node.parentElement;
      var tab = parent && (parent.closest('.rm-tab-bar-tab') || parent.closest('[class*="tab-bar-tab"]'));
      if (tab) {
        tab.click();
        return true;
      }
      if (parent && typeof parent.click === 'function') {
        parent.click();
        return true;
      }
    }
    return false;
  }

  function snapshot() {
    if (state.expireAt > 0 && state.expireAt < Date.now()) {
      state.identity = '';
      state.expireAt = 0;
    }
    var domCode = domIdentity();
    if (domCode && domCode !== state.identity) {
      state.identity = domCode;
      state.expireAt = Date.now() + 10 * 60 * 1000;
      state.capturedAt = Date.now();
      state.source = state.source || 'dom';
    }
    var bodyText = clean(document.body ? document.body.innerText : '').slice(0, 1600);
    var login = !state.identity && /登录|手机号|验证码|打开拼多多APP/.test(bodyText);
    return JSON.stringify({
      code: state.identity,
      expireAt: state.expireAt,
      source: state.source,
      parcels: readParcels(),
      login: login,
      body: bodyText,
      title: document.title,
      url: location.href
    });
  }

  var originalOpen = XMLHttpRequest.prototype.open;
  XMLHttpRequest.prototype.open = function () {
    var args = Array.prototype.slice.call(arguments);
    if (args.length > 1) {
      args[1] = route(args[1]);
      this.__jmdxMappedUrl = String(args[1]);
    }
    return originalOpen.apply(this, args);
  };

  var originalSend = XMLHttpRequest.prototype.send;
  XMLHttpRequest.prototype.send = function () {
    var xhr = this;
    if (!xhr.__jmdxCaptureBound) {
      xhr.__jmdxCaptureBound = true;
      xhr.addEventListener('load', function () {
        try {
          var url = xhr.__jmdxMappedUrl || xhr.responseURL || '';
          if (xhr.responseType === 'json') {
            if (isIdentityApi(url)) captureJson(xhr.response, 'xhr');
          } else if (!xhr.responseType || xhr.responseType === 'text') {
            captureResponse(url, xhr.responseText);
          }
        } catch (error) {
          state.lastError = 'xhr capture failed';
        }
      });
    }
    return originalSend.apply(this, arguments);
  };

  var originalFetch = window.fetch;
  if (typeof originalFetch === 'function') {
    window.fetch = function (input, init) {
      var originalUrl = typeof input === 'string' ? input : (input && input.url) || '';
      var mapped = route(input);
      if (typeof input === 'string') {
        input = mapped;
      } else if (typeof Request !== 'undefined' && input instanceof Request && mapped !== originalUrl) {
        input = new Request(mapped, input);
      }
      var promise = originalFetch.call(this, input, init);
      if (isIdentityApi(originalUrl)) {
        promise.then(function (response) {
          try {
            response.clone().text().then(function (text) {
              captureResponse(originalUrl, text);
            }).catch(function () {});
          } catch (error) {}
        }).catch(function () {});
      }
      return promise;
    };
  }

  window.__jmdxCampusPdd = {
    snapshot: snapshot,
    openParcelsTab: openParcelsTab,
    route: route
  };
  console.info('__JMDX_PDD_BRIDGE__:ready');
})();
