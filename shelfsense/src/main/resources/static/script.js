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
      card.style.display = name.includes(text) ? '' : 'none';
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
