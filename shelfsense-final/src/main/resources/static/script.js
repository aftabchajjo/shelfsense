// 1. Ask before risky actions: any button with data-confirm="message"
document.querySelectorAll('button[data-confirm]').forEach(function (btn) {
  btn.addEventListener('click', function (e) {
    if (!confirm(btn.dataset.confirm)) {
      e.preventDefault();   // stops the form from being submitted
    }
  });
});

// 2. Show / Hide password. The label always follows the real state of the box.
function syncToggle(btn) {
  btn.textContent = btn.previousElementSibling.type === 'password' ? 'Show' : 'Hide';
}
document.querySelectorAll('.pw-toggle').forEach(function (btn) {
  btn.hidden = false;   // the button only appears when JavaScript is working
  btn.addEventListener('click', function () {
    var box = btn.previousElementSibling;
    box.type = box.type === 'password' ? 'text' : 'password';
    syncToggle(btn);
  });
  syncToggle(btn);
});
// Coming back with the Back button: hide the password again
window.addEventListener('pageshow', function () {
  document.querySelectorAll('.pw-toggle').forEach(function (btn) {
    btn.previousElementSibling.type = 'password';
    syncToggle(btn);
  });
});

// 3. Fade out green success messages after 4 seconds
document.querySelectorAll('.flash.success').forEach(function (box) {
  setTimeout(function () {
    box.style.transition = 'opacity 0.6s';
    box.style.opacity = '0';
    setTimeout(function () { box.remove(); }, 600);
  }, 4000);
});

// 4. Live search: hide cards that don't match what is being typed
var searchBox = document.querySelector('.toolbar input[name="q"]');
if (searchBox) {
  searchBox.addEventListener('input', function () {
    var text = searchBox.value.toLowerCase();
    document.querySelectorAll('.card').forEach(function (card) {
      var name = card.querySelector('h3').textContent.toLowerCase();
      var bc = (card.dataset.barcode || '').toLowerCase();
      var loc = (card.dataset.location || '').toLowerCase();
      card.style.display = (name.includes(text) || bc.includes(text) || loc.includes(text)) ? '' : 'none';
    });
  });
}

// 5. Add item page: when you type a product you added before, its category and unit are picked
var productList = document.getElementById('products');
var nameInput = document.getElementById('name');
if (productList && nameInput) {
  nameInput.addEventListener('change', function () {
    var typed = nameInput.value.trim().toLowerCase();
    var cat = document.getElementById('category');
    var unit = document.getElementById('unit');
    Array.prototype.forEach.call(productList.options, function (o) {
      if (o.value.toLowerCase() !== typed) return;
      if (cat && !cat.value && o.dataset.category) cat.value = o.dataset.category;
      if (unit && o.dataset.unit) { unit.value = o.dataset.unit; syncUnit(); }
    });
  });
}

// 6. Quick expiry buttons: "7 days" sets the expiry date to today + 7
document.querySelectorAll('.quick button[data-days]').forEach(function (btn) {
  btn.addEventListener('click', function () {
    var d = new Date();
    d.setDate(d.getDate() + parseInt(btn.dataset.days, 10));
    var month = ('0' + (d.getMonth() + 1)).slice(-2);
    var day = ('0' + d.getDate()).slice(-2);
    document.getElementById('expiryDate').value = d.getFullYear() + '-' + month + '-' + day;
  });
});

// 6b. Quick location chips on the Add/Edit form
document.querySelectorAll('.loc-chips button[data-loc]').forEach(function (btn) {
  btn.addEventListener('click', function () {
    var locBox = document.getElementById('location');
    if (locBox) locBox.value = btn.dataset.loc;
  });
});

// 7. Quantity box: whole numbers for pieces, decimals for kg and litres
function syncUnit() {
  var unit = document.getElementById('unit');
  var qty = document.getElementById('quantity');
  if (!unit || !qty) return;
  var pieces = unit.value === 'pcs';
  qty.step = pieces ? '1' : '0.01';
  qty.min = pieces ? '1' : '0.01';
}
var unitBox = document.getElementById('unit');
if (unitBox) { unitBox.addEventListener('change', syncUnit); syncUnit(); }

// 8. Security question: the hint in the answer box follows the chosen question
var questionBox = document.getElementById('question');
var answerBox = document.getElementById('answer');
if (questionBox && answerBox) {
  var hints = ['Name of your first pet', 'Name of your childhood best friend',
               'City where you were born', 'Name of your first school'];
  var showHint = function () { answerBox.placeholder = hints[questionBox.selectedIndex] || 'Your answer'; };
  questionBox.addEventListener('change', showHint);
  showHint();
}

// 9. Phone menu: the three-bar button slides the menu in from the right
var menuBtn = document.querySelector('.menu-btn');
var menuBox = document.getElementById('mainMenu');
var menuShade = document.querySelector('.menu-backdrop');
function setMenu(open) {
  if (!menuBox) return;
  menuBox.classList.toggle('open', open);
  if (menuShade) menuShade.classList.toggle('show', open);
  if (menuBtn) menuBtn.setAttribute('aria-expanded', open ? 'true' : 'false');
  document.body.style.overflow = open ? 'hidden' : '';
}
if (menuBtn && menuBox) {
  menuBtn.addEventListener('click', function () { setMenu(!menuBox.classList.contains('open')); });
  var menuClose = menuBox.querySelector('.menu-close');
  if (menuClose) menuClose.addEventListener('click', function () { setMenu(false); });
  if (menuShade) menuShade.addEventListener('click', function () { setMenu(false); });
  menuBox.addEventListener('click', function (e) { if (e.target.closest('a')) setMenu(false); });
  document.addEventListener('keydown', function (e) { if (e.key === 'Escape') setMenu(false); });
  window.addEventListener('resize', function () { if (window.innerWidth > 860) setMenu(false); });
  window.addEventListener('pageshow', function () { setMenu(false); });
}

// 10. Pictures: choose a photo or take one with the camera. It is shrunk before it is sent.
var photoField = document.getElementById('photoField');
var setPhotoFromBlob = null;
var photoAutoFilled = false;
if (photoField) {
  var photoPreview = document.getElementById('photoPreview');
  var photoPick = document.getElementById('photoPick');
  var photoShoot = document.getElementById('photoShoot');
  var clearPhoto = document.getElementById('clearPhoto');
  var removeFlag = document.getElementById('removePhoto');
  var cameraModal = document.getElementById('cameraModal');
  var cameraVideo = document.getElementById('cameraVideo');
  var cameraStream = null;

  function showPicture(url) {
    photoPreview.innerHTML = '';
    var img = document.createElement('img');
    img.alt = '';
    img.src = url;
    photoPreview.appendChild(img);
  }

  // Shrinks the picture to about 1000 px and under 650 KB, then puts it in the form
  function useImage(source) {
    var url = URL.createObjectURL(source);
    var img = new Image();
    img.onload = function () {
      var scale = Math.min(1, 1000 / Math.max(img.width, img.height));
      var canvas = document.createElement('canvas');
      canvas.width = Math.round(img.width * scale);
      canvas.height = Math.round(img.height * scale);
      canvas.getContext('2d').drawImage(img, 0, 0, canvas.width, canvas.height);
      URL.revokeObjectURL(url);
      var tryQuality = function (q) {
        canvas.toBlob(function (blob) {
          if (blob.size > 650000 && q > 0.35) { tryQuality(q - 0.15); return; }
          var list = new DataTransfer();
          list.items.add(new File([blob], 'photo.jpg', { type: 'image/jpeg' }));
          photoField.files = list.files;
          removeFlag.value = 'false';
          var copyBox = document.getElementById('copyPhotoFrom');
          if (copyBox) { copyBox.value = ''; copyBox.disabled = true; }
          showPicture(URL.createObjectURL(blob));
          clearPhoto.hidden = false;
        }, 'image/jpeg', q);
      };
      tryQuality(0.82);
    };
    img.onerror = function () { URL.revokeObjectURL(url); alert('Sorry, that file is not a picture we can use.'); };
    img.src = url;
  }
  setPhotoFromBlob = useImage;

  document.getElementById('pickPhoto').addEventListener('click', function () { photoPick.click(); });
  photoPick.addEventListener('change', function () { if (photoPick.files[0]) { photoAutoFilled = false; useImage(photoPick.files[0]); } photoPick.value = ''; });
  photoShoot.addEventListener('change', function () { if (photoShoot.files[0]) { photoAutoFilled = false; useImage(photoShoot.files[0]); } photoShoot.value = ''; });

  function closeCamera() {
    if (cameraStream) cameraStream.getTracks().forEach(function (t) { t.stop(); });
    cameraStream = null;
    cameraModal.hidden = true;
  }

  // Phones open their own camera. Computers show a small camera window.
  document.getElementById('takePhoto').addEventListener('click', function () {
    var phone = window.matchMedia('(pointer: coarse)').matches;
    if (phone || !navigator.mediaDevices || !navigator.mediaDevices.getUserMedia) { photoShoot.click(); return; }
    navigator.mediaDevices.getUserMedia({ video: true }).then(function (stream) {
      cameraStream = stream;
      cameraVideo.srcObject = stream;
      cameraModal.hidden = false;
    }).catch(function () { alert('The camera could not be opened. You can choose a photo instead.'); });
  });
  document.getElementById('snapBtn').addEventListener('click', function () {
    var canvas = document.createElement('canvas');
    canvas.width = cameraVideo.videoWidth;
    canvas.height = cameraVideo.videoHeight;
    canvas.getContext('2d').drawImage(cameraVideo, 0, 0);
    canvas.toBlob(function (blob) { closeCamera(); if (blob) { photoAutoFilled = false; useImage(blob); } }, 'image/jpeg', 0.9);
  });
  document.getElementById('cameraCancel').addEventListener('click', closeCamera);

  clearPhoto.addEventListener('click', function () {
    photoField.value = '';
    photoAutoFilled = false;
    removeFlag.value = 'true';
    var copyBox = document.getElementById('copyPhotoFrom');
    if (copyBox) { copyBox.value = ''; copyBox.disabled = true; }
    photoPreview.innerHTML = '<span>📷</span>';
    clearPhoto.hidden = true;
  });
}

// 11. Tap a round product picture to see it big. Tap again, or press Esc, to close.
document.addEventListener('click', function (e) {
  var thumb = e.target.closest('.thumb:not(.empty)');
  if (!thumb) return;
  var small = thumb.querySelector('img');
  if (!small) return;
  var shade = document.createElement('div');
  shade.className = 'lightbox';
  var big = document.createElement('img');
  big.alt = '';
  big.src = small.src;
  shade.appendChild(big);
  shade.addEventListener('click', function () { shade.remove(); });
  document.body.appendChild(shade);
});
document.addEventListener('keydown', function (e) {
  if (e.key === 'Escape') document.querySelectorAll('.lightbox').forEach(function (b) { b.remove(); });
});

// 12. Barcode scanner (camera in the browser + lookup from shop memory or Open Food Facts)
var barcodeModal = document.getElementById('barcodeModal');
if (barcodeModal) {
  var qrScanner = null;
  var scanLocked = false;
  var barcodeCancel = document.getElementById('barcodeCancel');

  function stopBarcodeScanner() {
    barcodeModal.hidden = true;
    if (!qrScanner) return;
    var active = qrScanner;
    qrScanner = null;
    try {
      active.stop().then(function () { active.clear(); }).catch(function () {});
    } catch (e) {}
  }

  function openBarcodeScanner(onCode) {
    if (typeof Html5Qrcode === 'undefined') {
      alert('Barcode scanner library could not load. Please check your internet connection or type the barcode.');
      return;
    }
    scanLocked = false;
    barcodeModal.hidden = false;
    qrScanner = new Html5Qrcode('barcodeReader');
    qrScanner.start(
      { facingMode: 'environment' },
      { fps: 10, qrbox: { width: 260, height: 140 } },
      function (decodedText) {
        if (scanLocked) return;
        scanLocked = true;
        stopBarcodeScanner();
        onCode(decodedText.trim());
      },
      function () {}
    ).catch(function () {
      stopBarcodeScanner();
      alert('Camera could not be opened. Allow camera access or type the barcode number manually.');
    });
  }

  if (barcodeCancel) barcodeCancel.addEventListener('click', stopBarcodeScanner);
  document.addEventListener('keydown', function (e) {
    if (e.key === 'Escape' && !barcodeModal.hidden) stopBarcodeScanner();
  });

  // Add / Edit item page: scan or look up barcode to auto-fill product details
  var barcodeInput = document.getElementById('barcode');
  var scanBarcodeBtn = document.getElementById('scanBarcodeBtn');
  var lookupBarcodeBtn = document.getElementById('lookupBarcodeBtn');
  var barcodeStatus = document.getElementById('barcodeStatus');

  function setBarcodeStatus(msg, tone) {
    if (!barcodeStatus) return;
    barcodeStatus.textContent = msg;
    barcodeStatus.className = 'barcode-status' + (tone ? ' ' + tone : '');
  }

  function lookupBarcode(code) {
    code = (code || '').replace(/[^0-9A-Za-z-]/g, '');
    if (!code || code.length < 4) {
      setBarcodeStatus('Enter at least 4 characters to look up a barcode.', 'warn');
      return;
    }
    if (barcodeInput) barcodeInput.value = code;
    setBarcodeStatus('Looking up barcode ' + code + '...');

    fetch('/api/barcode/' + encodeURIComponent(code))
      .then(function (r) { return r.json(); })
      .then(function (data) {
        if (!data.found) {
          setBarcodeStatus('New barcode! Enter the details once and ShelfSense will remember it next time.', 'warn');
          var nameBox = document.getElementById('name');
          if (nameBox && !nameBox.value) nameBox.focus();
          return;
        }
        var nameBox = document.getElementById('name');
        var catBox = document.getElementById('category');
        var unitBox = document.getElementById('unit');
        var costBox = document.getElementById('cost');
        var mrpBox = document.getElementById('sellingPrice');
        var expiryBox = document.getElementById('expiryDate');
        var copyBox = document.getElementById('copyPhotoFrom');
        var previewBox = document.getElementById('photoPreview');
        var clearBtn = document.getElementById('clearPhoto');
        var pField = document.getElementById('photoField');

        if (nameBox && data.name) nameBox.value = data.name;
        if (catBox && data.category) catBox.value = data.category;
        if (unitBox && data.unit) { unitBox.value = data.unit; syncUnit(); }

        // Customer / shopkeeper always enters Purchase Price, MRP and Expiry Date for this batch
        if (costBox && !costBox.value) costBox.value = '';
        if (mrpBox && !mrpBox.value) mrpBox.value = '';

        var userPickedPhoto = pField && pField.files.length > 0 && !photoAutoFilled;
        if (!userPickedPhoto) {
          if (data.photoId && copyBox && previewBox) {
            var remFlag = document.getElementById('removePhoto');
            if (remFlag) remFlag.value = 'false';
            if (pField) pField.value = '';
            copyBox.value = data.photoId;
            copyBox.disabled = false;
            photoAutoFilled = true;
            previewBox.innerHTML = '<img src="/photo/' + data.photoId + '?v=' + (data.photoVersion || 1) + '" alt="">';
            if (clearBtn) clearBtn.hidden = false;
          } else if (data.imageUrl && setPhotoFromBlob) {
            fetch(data.imageUrl)
              .then(function (imgRes) { return imgRes.ok ? imgRes.blob() : null; })
              .then(function (blob) {
                if (blob) {
                  photoAutoFilled = true;
                  setPhotoFromBlob(blob);
                }
              })
              .catch(function () {});
          } else if (photoAutoFilled && previewBox) {
            if (pField) pField.value = '';
            if (copyBox) { copyBox.value = ''; copyBox.disabled = true; }
            photoAutoFilled = false;
            previewBox.innerHTML = '<span>📷</span>';
            if (clearBtn) clearBtn.hidden = true;
          }
        }

        if (data.source === 'shop') {
          setBarcodeStatus('Loaded name, category & image. Please enter Purchase price, MRP & Expiry date.', 'ok');
        } else if (data.source === 'catalog') {
          setBarcodeStatus('Found in ShelfSense catalog. Please enter Purchase price, MRP & Expiry date.', 'ok');
        } else {
          setBarcodeStatus('Found online via Open Food Facts. Please enter Purchase price, MRP & Expiry date.', 'ok');
        }
        if (costBox && !costBox.value) costBox.focus();
        else if (expiryBox && !expiryBox.value) expiryBox.focus();
      })
      .catch(function () {
        setBarcodeStatus('Could not look up barcode right now. You can type the details manually.', 'warn');
      });
  }

  if (scanBarcodeBtn) {
    scanBarcodeBtn.addEventListener('click', function () {
      openBarcodeScanner(lookupBarcode);
    });
  }
  if (lookupBarcodeBtn && barcodeInput) {
    lookupBarcodeBtn.addEventListener('click', function () {
      lookupBarcode(barcodeInput.value);
    });
  }
  // Supports USB/Bluetooth handheld barcode guns (they type the code and press Enter)
  if (barcodeInput) {
    barcodeInput.addEventListener('keydown', function (e) {
      if (e.key === 'Enter') {
        e.preventDefault();
        lookupBarcode(barcodeInput.value);
      }
    });
  }

  // Dashboard page: scan a barcode to filter inventory to that product
  var dashScanBtn = document.getElementById('dashScanBtn');
  if (dashScanBtn && searchBox) {
    dashScanBtn.addEventListener('click', function () {
      openBarcodeScanner(function (code) {
        searchBox.value = code;
        if (searchBox.form) searchBox.form.submit();
      });
    });
  }
}

// 13. Register PWA service worker so the site can be installed as an app on phones
if ('serviceWorker' in navigator) {
  navigator.serviceWorker.register('/sw.js').catch(function () {});
}
