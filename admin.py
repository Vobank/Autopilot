# -*- coding: utf-8 -*-
"""
ПК-админка «Автопилот».
Нажимаешь на готовую автоматизацию — она сразу уезжает на телефон (через ADB).
Телефон выполняет правила сам, даже когда ПК выключен.
Открывается на http://127.0.0.1:5007
"""
import os
import json
import shutil
import subprocess
import threading

from flask import Flask, request, jsonify, render_template_string

BASE = os.path.dirname(os.path.abspath(__file__))
LOCAL_RULES = os.path.join(BASE, "admin_rules.json")

ADB = r"D:\Tools\platform-tools\adb.exe"
if not os.path.exists(ADB):
    ADB = shutil.which("adb") or "adb"

PKG = "com.vova.autopilot"
PHONE_DIR = f"/sdcard/Android/data/{PKG}/files"
PHONE_RULES = f"{PHONE_DIR}/rules.json"
PHONE_LOG = f"{PHONE_DIR}/log.txt"

app = Flask(__name__)

DEFAULT_RULES = {"enabled": True, "rules": []}


def adb(*args, timeout=20):
    try:
        r = subprocess.run([ADB, *args], capture_output=True, text=True,
                           encoding="utf-8", errors="replace", timeout=timeout)
        return r.returncode, (r.stdout or "") + (r.stderr or "")
    except Exception as e:
        return 1, str(e)


def device_connected():
    code, out = adb("devices")
    if code != 0:
        return False, ""
    for line in out.splitlines()[1:]:
        if "\tdevice" in line:
            return True, line.split("\t")[0]
    return False, ""


def device_model():
    code, out = adb("shell", "getprop", "ro.product.marketname")
    name = out.strip()
    if not name:
        code, out = adb("shell", "getprop", "ro.product.model")
        name = out.strip()
    return name or "телефон"


def load_local():
    if os.path.exists(LOCAL_RULES):
        try:
            with open(LOCAL_RULES, encoding="utf-8") as f:
                return json.load(f)
        except Exception:
            pass
    return DEFAULT_RULES


def save_local(data):
    with open(LOCAL_RULES, "w", encoding="utf-8") as f:
        json.dump(data, f, ensure_ascii=False, indent=2)


def push_to_phone(data):
    tmp = os.path.join(BASE, "_push_rules.json")
    with open(tmp, "w", encoding="utf-8") as f:
        json.dump(data, f, ensure_ascii=False, indent=2)
    adb("shell", "mkdir", "-p", PHONE_DIR)
    code, out = adb("push", tmp, PHONE_RULES)
    try:
        os.remove(tmp)
    except Exception:
        pass
    return code == 0, out


PAGE = r"""
<!doctype html><html lang="ru"><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>Автопилот</title>
<style>
:root{--bg:#0b0b11;--card:#17171f;--card2:#1d1d28;--line:#2a2a38;--txt:#f0f0f6;
--mut:#9496ab;--pri:#8b6cff;--pri2:#6f4ff0;--ok:#2ecc71;--bad:#ff5c77;--glow:rgba(139,108,255,.35);}
*{box-sizing:border-box}
body{margin:0;background:radial-gradient(1200px 500px at 50% -200px,#1b1636,#0b0b11 60%);
color:var(--txt);font-family:"Segoe UI",system-ui,sans-serif;font-size:15px;-webkit-font-smoothing:antialiased}
.wrap{max-width:960px;margin:0 auto;padding:22px 18px 70px}
.head{display:flex;align-items:center;justify-content:space-between;gap:12px;flex-wrap:wrap;margin-bottom:6px}
.logo{font-size:26px;font-weight:800;display:flex;align-items:center;gap:10px}
.status{display:flex;align-items:center;gap:8px;background:var(--card);border:1px solid var(--line);
border-radius:999px;padding:7px 14px;font-size:13px}
.dot{width:9px;height:9px;border-radius:50%;background:var(--bad)}
.dot.on{background:var(--ok);box-shadow:0 0 10px var(--ok)}
.lead{color:var(--mut);margin:0 0 18px;font-size:14.5px;line-height:1.5}.lead b{color:var(--txt)}
.section-t{font-size:13px;text-transform:uppercase;letter-spacing:1.2px;color:var(--mut);margin:26px 0 12px;font-weight:700}
.grid{display:grid;grid-template-columns:repeat(auto-fill,minmax(250px,1fr));gap:14px}
.preset{background:var(--card);border:1px solid var(--line);border-radius:16px;padding:16px;
display:flex;flex-direction:column;gap:8px;transition:.15s;position:relative}
.preset.active{border-color:var(--pri);box-shadow:0 0 0 1px var(--pri),0 8px 30px -12px var(--glow);
background:linear-gradient(180deg,rgba(139,108,255,.09),transparent)}
.preset .emoji{font-size:30px;line-height:1}
.preset .ttl{font-size:16px;font-weight:700}
.preset .desc{font-size:13px;color:var(--mut);line-height:1.45;flex:1}
.preset input.param{margin-top:2px}
.toggle{display:flex;align-items:center;gap:9px;margin-top:4px;cursor:pointer;user-select:none}
.sw{width:46px;height:26px;border-radius:14px;background:var(--line);position:relative;transition:.2s;flex:none}
.sw::after{content:"";position:absolute;width:20px;height:20px;border-radius:50%;background:#fff;top:3px;left:3px;transition:.2s}
.preset.active .sw{background:var(--pri)}.preset.active .sw::after{left:23px}
.sw-label{font-size:13.5px;font-weight:600;color:var(--mut)}.preset.active .sw-label{color:var(--pri)}
.card{background:var(--card);border:1px solid var(--line);border-radius:16px;padding:18px;margin-top:14px}
.myrule{display:flex;align-items:center;justify-content:space-between;gap:10px;padding:11px 0;border-bottom:1px solid var(--line)}
.myrule:last-child{border-bottom:0}.myrule .t{font-weight:600}.myrule .d{font-size:12.5px;color:var(--mut);margin-top:2px}
.ibtn{background:var(--card2);border:1px solid var(--line);color:var(--txt);border-radius:8px;padding:6px 11px;font-size:13px;cursor:pointer}
.ibtn:hover{background:#262633}.ibtn.r{color:var(--bad)}
.btn{background:var(--pri);color:#fff;border:0;border-radius:11px;padding:11px 20px;font-size:15px;font-weight:600;cursor:pointer}
.btn:hover{background:var(--pri2)}
.ghost{background:transparent;border:1px solid var(--line);color:var(--mut);border-radius:11px;padding:11px 18px;
font-size:14px;cursor:pointer;width:100%;text-align:left;margin-top:14px}
.ghost:hover{color:var(--txt);border-color:var(--pri)}
label{display:block;font-size:12px;color:var(--mut);margin:10px 0 4px}
input,select,textarea{width:100%;background:#0f0f17;border:1px solid var(--line);color:var(--txt);
border-radius:9px;padding:9px 11px;font-size:14px;font-family:inherit}
.row{display:flex;gap:10px;flex-wrap:wrap}.row>div{flex:1;min-width:120px}
.days label{display:inline-flex;align-items:center;gap:4px;margin:0 10px 6px 0;color:var(--txt);font-size:13px}
.days input{width:auto}
.hidden{display:none}
.alist{margin-top:10px}
.achip{display:flex;align-items:center;justify-content:space-between;background:var(--card2);border:1px solid var(--line);
border-radius:9px;padding:8px 12px;margin-bottom:6px;font-size:13px}
#log{background:#07070c;border:1px solid var(--line);border-radius:10px;padding:12px;height:170px;overflow:auto;
font-family:Consolas,monospace;font-size:12px;white-space:pre-wrap;color:#8ce0b0}
.toast{position:fixed;bottom:22px;left:50%;transform:translateX(-50%) translateY(20px);background:#16331f;
border:1px solid var(--ok);color:#b9f5cf;padding:12px 20px;border-radius:12px;opacity:0;transition:.25s;pointer-events:none;font-weight:600}
.toast.show{opacity:1;transform:translateX(-50%) translateY(0)}
.toast.err{background:#3a1620;border-color:var(--bad);color:#ffc2cd}
.hint{background:var(--card2);border:1px dashed var(--line);border-radius:12px;padding:12px 14px;color:var(--mut);
font-size:13px;line-height:1.5;margin-bottom:4px}
</style></head><body><div class="wrap">

<div class="head">
  <div class="logo">🤖 Автопилот</div>
  <div class="status"><span id="dot" class="dot"></span><span id="devtxt">проверка…</span></div>
</div>
<p class="lead">Нажми на карточку — автоматизация <b>сразу включится на телефоне</b>. Телефон выполняет её сам, даже когда компьютер выключен.</p>
<div id="phoneWarn" class="hint hidden">📱 Телефон не подключён кабелем. Изменения сохранятся и уедут на телефон, когда подключишь его по USB.</div>

<div class="section-t">Готовые автоматизации</div>
<div id="presets" class="grid"></div>

<div id="myWrap" class="hidden">
  <div class="section-t">Мои правила</div>
  <div id="myrules" class="card"></div>
</div>

<button class="ghost" id="advBtn" onclick="toggleAdv()">⚙️ Создать своё правило (для продвинутых) ▾</button>
<div id="builder" class="card hidden">
  <label>Название правила</label>
  <input type="text" id="f_name" placeholder="Например: Приехал на работу">

  <label style="margin-top:14px">КОГДА (условие)</label>
  <select id="f_trigger" onchange="onTrig()">
    <option value="time">🕐 В заданное время</option>
    <option value="wifi_connected">📶 Подключился к Wi-Fi сети</option>
    <option value="wifi_disconnected">📵 Отключился от Wi-Fi</option>
    <option value="bluetooth_connected">🔵 Подключилось Bluetooth-устройство</option>
    <option value="bluetooth_disconnected">⚫ Отключилось Bluetooth-устройство</option>
    <option value="battery_below">🪫 Батарея ниже %</option>
    <option value="battery_above">🔋 Батарея зарядилась до %</option>
    <option value="power_connected">🔌 Поставили на зарядку</option>
    <option value="power_disconnected">⚡ Сняли с зарядки</option>
    <option value="headset_plugged">🎧 Подключили наушники</option>
    <option value="headset_unplugged">🔇 Отключили наушники</option>
    <option value="screen_unlocked">🔓 Разблокировал телефон</option>
    <option value="screen_off">🌙 Заблокировал (экран погас)</option>
  </select>

  <div id="trig_time">
    <div class="row">
      <div><label>Час (0-23)</label><input type="number" id="t_hour" min="0" max="23" value="23"></div>
      <div><label>Минута</label><input type="number" id="t_min" min="0" max="59" value="0"></div>
    </div>
    <label>Дни недели</label>
    <div class="days" id="t_days">
      <label><input type="checkbox" value="1" checked>Пн</label><label><input type="checkbox" value="2" checked>Вт</label>
      <label><input type="checkbox" value="3" checked>Ср</label><label><input type="checkbox" value="4" checked>Чт</label>
      <label><input type="checkbox" value="5" checked>Пт</label><label><input type="checkbox" value="6" checked>Сб</label>
      <label><input type="checkbox" value="7" checked>Вс</label>
    </div>
  </div>
  <div id="trig_ssid" class="hidden"><label>Название Wi-Fi сети (точно как в телефоне)</label><input type="text" id="t_ssid" placeholder="MyHomeWiFi"></div>
  <div id="trig_device" class="hidden"><label>Имя Bluetooth-устройства (можно часть)</label><input type="text" id="t_device" placeholder="например: Car или Redmi Buds"></div>
  <div id="trig_level" class="hidden"><label>Уровень батареи, %</label><input type="number" id="t_level" min="1" max="99" value="15"></div>

  <div id="trig_window" class="hidden">
    <label><input type="checkbox" id="t_winon" style="width:auto"> Только в промежутке времени</label>
    <div class="row"><div><label>с часа</label><input type="number" id="t_winfrom" min="0" max="23" value="9"></div>
    <div><label>до часа</label><input type="number" id="t_winto" min="0" max="23" value="18"></div></div>
  </div>

  <label style="margin-top:16px">ЧТО СДЕЛАТЬ (можно несколько действий)</label>
  <select id="f_action" onchange="onAct()">
    <option value="dnd">🔕 Режим «Не беспокоить»</option>
    <option value="ringer">🔔 Звук телефона (обычный/вибро/тихо)</option>
    <option value="media_volume">🎵 Громкость медиа</option>
    <option value="ring_volume">📞 Громкость звонка</option>
    <option value="notif_volume">🔔 Громкость уведомлений</option>
    <option value="alarm_volume">⏰ Громкость будильника</option>
    <option value="brightness">💡 Яркость экрана</option>
    <option value="autobrightness">🌗 Автояркость</option>
    <option value="screen_timeout">⏱️ Время до блокировки экрана</option>
    <option value="autorotate">🔄 Автоповорот экрана</option>
    <option value="media_control">⏯️ Управление музыкой</option>
    <option value="flashlight">🔦 Фонарик</option>
    <option value="open_url">🌐 Открыть сайт</option>
    <option value="launch_app">📱 Запустить приложение</option>
    <option value="notify">💬 Показать уведомление</option>
    <option value="speak">🗣️ Сказать голосом</option>
  </select>
  <div id="act_mode_onoff" class="hidden"><label>Режим</label><select id="a_onoff"><option value="on">Включить</option><option value="off">Выключить</option></select></div>
  <div id="act_ringer" class="hidden"><label>Звук</label><select id="a_ringer"><option value="normal">Обычный</option><option value="vibrate">Вибро</option><option value="silent">Без звука</option></select></div>
  <div id="act_percent" class="hidden"><label>Значение, %</label><input type="number" id="a_pct" min="0" max="100" value="50"></div>
  <div id="act_seconds" class="hidden"><label>Секунд до блокировки (15–1800)</label><input type="number" id="a_sec" min="15" max="1800" value="30"></div>
  <div id="act_media" class="hidden"><label>Действие</label><select id="a_media"><option value="play_pause">Пауза / играть</option><option value="next">Следующий трек</option><option value="previous">Предыдущий трек</option></select></div>
  <div id="act_url" class="hidden"><label>Адрес сайта</label><input type="text" id="a_url" placeholder="youtube.com"></div>
  <div id="act_text" class="hidden"><label>Текст</label><input type="text" id="a_text" placeholder="Текст уведомления или фразы"></div>
  <div id="act_app" class="hidden"><label>Приложение</label><select id="a_pkg"><option value="">— список —</option></select></div>

  <button class="ibtn" style="margin-top:12px" onclick="addAct()">➕ Добавить это действие</button>
  <div class="alist" id="alist"></div>

  <button class="btn" style="margin-top:14px" onclick="saveCustom()">💾 Сохранить правило и отправить</button>
</div>

<div class="section-t">Журнал телефона <span style="text-transform:none;letter-spacing:0;font-weight:400">(что сработало)</span></div>
<div class="card" style="margin-top:0">
  <div id="log">—</div>
  <button class="ibtn" style="margin-top:10px" onclick="loadLog()">↻ Обновить журнал</button>
</div>

</div>
<div id="toast" class="toast"></div>
<script>
const $=id=>document.getElementById(id);
let data={enabled:true,rules:[]};
let pendingActs=[];

const PRESETS=[
 {key:'night',emoji:'🌙',title:'Тишина ночью',desc:'Каждый день в 23:00 включать «Не беспокоить».',
  sig:{trig:'time',act:'dnd',mode:'on'},
  rules:[{name:'Тишина ночью (23:00)',trigger:{type:'time',hour:23,minute:0,days:[1,2,3,4,5,6,7]},actions:[{type:'dnd',mode:'on'}]}]},
 {key:'morning',emoji:'☀️',title:'Утром звук обратно',desc:'В 08:00 выключать «Не беспокоить».',
  sig:{trig:'time',act:'dnd',mode:'off'},
  rules:[{name:'Утро (08:00) — звук вкл',trigger:{type:'time',hour:8,minute:0,days:[1,2,3,4,5,6,7]},actions:[{type:'dnd',mode:'off'}]}]},
 {key:'nightdim',emoji:'🔅',title:'Ночью тусклее',desc:'В 23:00 — яркость 15% и выключить автояркость, чтобы не слепило.',
  sig:{trig:'time',act:'brightness'},
  rules:[{name:'Ночью тусклее',trigger:{type:'time',hour:23,minute:0,days:[1,2,3,4,5,6,7]},actions:[{type:'autobrightness',mode:'off'},{type:'brightness',percent:15}]}]},
 {key:'morningbright',emoji:'🌗',title:'Утром автояркость',desc:'В 07:30 включать автояркость обратно.',
  sig:{trig:'time',act:'autobrightness'},
  rules:[{name:'Утро — автояркость',trigger:{type:'time',hour:7,minute:30,days:[1,2,3,4,5]},actions:[{type:'autobrightness',mode:'on'}]}]},
 {key:'hsloud',emoji:'🎧',title:'Наушники — громче',desc:'Подключил наушники — громкость медиа на максимум.',
  sig:{trig:'headset_plugged',act:'media_volume'},
  rules:[{name:'Наушники → громкость 100%',trigger:{type:'headset_plugged'},actions:[{type:'media_volume',percent:100}]}]},
 {key:'hsoff',emoji:'🔇',title:'Снял наушники — вибро',desc:'Отключил наушники — телефон на вибро.',
  sig:{trig:'headset_unplugged',act:'ringer'},
  rules:[{name:'Наушники сняты → вибро',trigger:{type:'headset_unplugged'},actions:[{type:'ringer',mode:'vibrate'}]}]},
 {key:'lowbat',emoji:'🪫',title:'Батарея садится',desc:'Заряд ниже 15% — предупредить уведомлением.',
  sig:{trig:'battery_below',act:'notify'},
  rules:[{name:'Батарея < 15%',trigger:{type:'battery_below',level:15},actions:[{type:'notify',text:'Батарея ниже 15%! Поставь на зарядку.'}]}]},
 {key:'battfull',emoji:'🔋',title:'Беречь батарею',desc:'Зарядилась до 85% — напомнить снять с зарядки (для здоровья батареи).',
  sig:{trig:'battery_above',act:'notify'},
  rules:[{name:'Зарядка до 85%',trigger:{type:'battery_above',level:85},actions:[{type:'notify',text:'Зарядилась до 85% — можно снять с зарядки.'}]}]},
 {key:'charge',emoji:'🔌',title:'Поставил на зарядку',desc:'Как поставишь заряжаться — скажет голосом «Зарядка пошла».',
  sig:{trig:'power_connected',act:'speak'},
  rules:[{name:'Зарядка → голос',trigger:{type:'power_connected'},actions:[{type:'speak',text:'Зарядка пошла'}]}]},
 {key:'homewifi',emoji:'🏠',title:'Дома (по Wi-Fi) — громче',desc:'Подключился к твоей домашней сети — громкость звонка и медиа вверх.',
  sig:{trig:'wifi_connected',act:'ring_volume'},param:{field:'ssid',ph:'Название домашней Wi-Fi сети'},
  rules:[{name:'Дома → громче',trigger:{type:'wifi_connected',ssid:'__PARAM__'},actions:[{type:'ring_volume',percent:80},{type:'media_volume',percent:70}]}]},
 {key:'carbt',emoji:'🚗',title:'В машине (Bluetooth)',desc:'Подключилась магнитола/колонка по Bluetooth — громкость вверх и запуск музыки.',
  sig:{trig:'bluetooth_connected',act:'media_volume'},param:{field:'device',ph:'Имя устройства (напр. часть названия)'},
  rules:[{name:'Машина → музыка',trigger:{type:'bluetooth_connected',device:'__PARAM__'},actions:[{type:'media_volume',percent:85},{type:'media_control',mode:'play_pause'}]}]},
];

function toast(t,ok=true){const e=$('toast');e.textContent=t;e.className='toast show'+(ok?'':' err');
 setTimeout(()=>e.className='toast'+(ok?'':' err'),2200);}
function normalize(){data.rules.forEach(r=>{if(!r.actions)r.actions=r.action?[r.action]:[];delete r.action;});}
function firstAct(r){return (r.actions&&r.actions[0])||{};}
function sigMatch(r,p){return r.trigger.type===p.sig.trig && firstAct(r).type===p.sig.act &&
 (!p.sig.mode || firstAct(r).mode===p.sig.mode);}
function presetActive(p){return data.rules.some(r=>r.preset===p.key || sigMatch(r,p));}

function renderPresets(){
 const box=$('presets');box.innerHTML='';
 PRESETS.forEach(p=>{
  const on=presetActive(p);
  const el=document.createElement('div');el.className='preset'+(on?' active':'');
  let paramHtml='';
  if(p.param && !on) paramHtml=`<input class="param" id="pp_${p.key}" placeholder="${p.param.ph}">`;
  el.innerHTML=`<div class="emoji">${p.emoji}</div><div class="ttl">${p.title}</div>
   <div class="desc">${p.desc}</div>${paramHtml}
   <div class="toggle"><div class="sw"></div><div class="sw-label">${on?'Включено':'Выключено'}</div></div>`;
  el.querySelector('.toggle').onclick=()=>togglePreset(p);
  box.appendChild(el);
 });
}
function renderMy(){
 const others=data.rules.filter(r=>!PRESETS.some(p=>r.preset===p.key||sigMatch(r,p)));
 $('myWrap').classList.toggle('hidden',others.length===0);
 const box=$('myrules');box.innerHTML='';
 others.forEach(r=>{
  const el=document.createElement('div');el.className='myrule';
  el.innerHTML=`<div><div class="t">${r.name}</div><div class="d">${descOf(r)}</div></div><button class="ibtn r">🗑</button>`;
  el.querySelector('button').onclick=()=>{data.rules=data.rules.filter(x=>x.id!==r.id);autosync('Правило удалено');};
  box.appendChild(el);
 });
}
const DAYS=['','Пн','Вт','Ср','Чт','Пт','Сб','Вс'];
function trigText(t){
 if(t.type==='time')return `в ${String(t.hour).padStart(2,'0')}:${String(t.minute).padStart(2,'0')}`;
 if(t.type==='battery_below')return `батарея < ${t.level}%`;
 if(t.type==='battery_above')return `зарядка до ${t.level}%`;
 if(t.type==='wifi_connected')return `Wi-Fi: ${t.ssid||'любая'}`;
 if(t.type==='wifi_disconnected')return `отключение Wi-Fi`;
 if(t.type==='bluetooth_connected')return `BT: ${t.device||'любое'}`;
 if(t.type==='bluetooth_disconnected')return `BT отключение`;
 return {power_connected:'на зарядку',power_disconnected:'с зарядки',headset_plugged:'наушники вкл',
  headset_unplugged:'наушники выкл',screen_unlocked:'разблокировка',screen_off:'экран погас'}[t.type]||t.type;}
function actText(a){
 const v={dnd:`Не беспокоить ${a.mode==='on'?'вкл':'выкл'}`,ringer:`звук: ${a.mode}`,
  media_volume:`громкость медиа ${a.percent}%`,ring_volume:`громкость звонка ${a.percent}%`,
  notif_volume:`громкость увед. ${a.percent}%`,alarm_volume:`громкость будильника ${a.percent}%`,
  brightness:`яркость ${a.percent}%`,autobrightness:`автояркость ${a.mode==='on'?'вкл':'выкл'}`,
  screen_timeout:`блокировка ${a.value}с`,autorotate:`автоповорот ${a.mode==='on'?'вкл':'выкл'}`,
  media_control:`музыка: ${a.mode}`,flashlight:`фонарик ${a.mode==='on'?'вкл':'выкл'}`,
  open_url:`сайт ${a.url}`,launch_app:`запуск ${a.pkg}`,notify:`уведомление`,speak:`сказать`};
 return v[a.type]||a.type;}
function descOf(r){return `${trigText(r.trigger)} → ${(r.actions||[]).map(actText).join(' + ')}`;}

function togglePreset(p){
 if(presetActive(p)){data.rules=data.rules.filter(r=>!(r.preset===p.key||sigMatch(r,p)));autosync(p.title+': выключено');return;}
 let paramVal='';
 if(p.param){paramVal=($('pp_'+p.key).value||'').trim();
  if(!paramVal){toast('Впиши '+(p.param.field==='ssid'?'название сети':'имя устройства'),false);return;}}
 p.rules.forEach((tpl,i)=>{
  const r=JSON.parse(JSON.stringify(tpl));r.id='r'+Date.now()+i;r.enabled=true;r.preset=p.key;
  if(p.param){if(r.trigger.ssid==='__PARAM__')r.trigger.ssid=paramVal;if(r.trigger.device==='__PARAM__')r.trigger.device=paramVal;}
  data.rules.push(r);
 });
 autosync(p.title+': включено ✓');
}

async function autosync(msg){
 data.enabled=true;renderPresets();renderMy();
 const r=await fetch('/save',{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify(data)});
 const d=await r.json();
 if(d.pushed)toast(msg||'Отправлено ✓');
 else if(d.saved)toast('Сохранено. Подключи телефон по USB — и оно уедет.',false);
 else toast('Ошибка',false);
}

// ---- конструктор ----
function toggleAdv(){const b=$('builder');const open=!b.classList.toggle('hidden');
 $('advBtn').textContent='⚙️ Создать своё правило (для продвинутых) '+(open?'▴':'▾');}
function onTrig(){const v=$('f_trigger').value;
 $('trig_time').classList.toggle('hidden',v!=='time');
 $('trig_ssid').classList.toggle('hidden',v!=='wifi_connected');
 $('trig_device').classList.toggle('hidden',!(v==='bluetooth_connected'||v==='bluetooth_disconnected'));
 $('trig_level').classList.toggle('hidden',!(v==='battery_below'||v==='battery_above'));
 $('trig_window').classList.toggle('hidden',v==='time');}
function onAct(){const v=$('f_action').value;
 const show=(id,c)=>$(id).classList.toggle('hidden',!c);
 show('act_mode_onoff',['dnd','autobrightness','autorotate','flashlight'].includes(v));
 show('act_ringer',v==='ringer');
 show('act_percent',['media_volume','ring_volume','notif_volume','alarm_volume','brightness'].includes(v));
 show('act_seconds',v==='screen_timeout');
 show('act_media',v==='media_control');
 show('act_url',v==='open_url');
 show('act_text',v==='notify'||v==='speak');
 show('act_app',v==='launch_app');}
function buildAct(){const v=$('f_action').value;const a={type:v};
 if(['dnd','autobrightness','autorotate','flashlight'].includes(v))a.mode=$('a_onoff').value;
 if(v==='ringer')a.mode=$('a_ringer').value;
 if(['media_volume','ring_volume','notif_volume','alarm_volume','brightness'].includes(v))a.percent=+$('a_pct').value;
 if(v==='screen_timeout')a.value=+$('a_sec').value;
 if(v==='media_control')a.mode=$('a_media').value;
 if(v==='open_url')a.url=$('a_url').value;
 if(v==='notify'||v==='speak')a.text=$('a_text').value;
 if(v==='launch_app')a.pkg=$('a_pkg').value;
 return a;}
function addAct(){pendingActs.push(buildAct());renderAlist();}
function renderAlist(){const box=$('alist');box.innerHTML='';
 pendingActs.forEach((a,i)=>{const el=document.createElement('div');el.className='achip';
  el.innerHTML=`<span>${actText(a)}</span><button class="ibtn r">✕</button>`;
  el.querySelector('button').onclick=()=>{pendingActs.splice(i,1);renderAlist();};box.appendChild(el);});}
function buildTrig(){const v=$('f_trigger').value;const t={type:v};
 if(v==='time'){t.hour=+$('t_hour').value;t.minute=+$('t_min').value;
  t.days=[...$('t_days').querySelectorAll('input:checked')].map(c=>+c.value);}
 if(v==='wifi_connected')t.ssid=$('t_ssid').value.trim();
 if(v==='bluetooth_connected'||v==='bluetooth_disconnected')t.device=$('t_device').value.trim();
 if(v==='battery_below'||v==='battery_above')t.level=+$('t_level').value;
 return t;}
function saveCustom(){
 let acts=pendingActs.slice();if(acts.length===0)acts=[buildAct()];
 const rule={id:'r'+Date.now(),name:$('f_name').value.trim()||'Моё правило',enabled:true,trigger:buildTrig(),actions:acts};
 if($('f_trigger').value!=='time' && $('t_winon').checked){rule.between={from:+$('t_winfrom').value,to:+$('t_winto').value};}
 data.rules.push(rule);pendingActs=[];renderAlist();$('f_name').value='';autosync('Правило сохранено ✓');
}

async function loadLog(){const r=await fetch('/log');const d=await r.json();
 $('log').textContent=(d.log||'').trim()||'(пока пусто или телефон не подключён)';$('log').scrollTop=1e9;}
async function loadApps(){const r=await fetch('/apps');const d=await r.json();const sel=$('a_pkg');
 sel.innerHTML='';(d.apps||[]).forEach(p=>{const o=document.createElement('option');o.value=p;o.textContent=p;sel.appendChild(o);});}
async function poll(){const r=await fetch('/state');const d=await r.json();
 $('dot').className='dot'+(d.connected?' on':'');
 $('devtxt').textContent=d.connected?(d.model+' на связи'):'телефон не подключён';
 $('phoneWarn').classList.toggle('hidden',d.connected);}

async function init(){const r=await fetch('/rules');data=await r.json();if(!data.rules)data.rules=[];
 normalize();renderPresets();renderMy();onTrig();onAct();loadApps();loadLog();poll();setInterval(poll,4000);}
init();
</script></body></html>
"""


@app.route("/")
def index():
    return render_template_string(PAGE)


@app.route("/state")
def state():
    ok, _ = device_connected()
    return jsonify(connected=ok, model=device_model() if ok else "")


@app.route("/rules")
def rules():
    ok, _ = device_connected()
    if ok:
        tmp = os.path.join(BASE, "_pull_rules.json")
        code, _ = adb("pull", PHONE_RULES, tmp)
        if code == 0 and os.path.exists(tmp):
            try:
                with open(tmp, encoding="utf-8") as f:
                    data = json.load(f)
                os.remove(tmp)
                save_local(data)
                return jsonify(data)
            except Exception:
                pass
    return jsonify(load_local())


@app.route("/save", methods=["POST"])
def save():
    data = request.get_json(force=True)
    save_local(data)
    ok, _ = device_connected()
    pushed = False
    if ok:
        pushed, _ = push_to_phone(data)
    return jsonify(saved=True, pushed=pushed)


@app.route("/log")
def log():
    ok, _ = device_connected()
    if not ok:
        return jsonify(log="")
    tmp = os.path.join(BASE, "_pull_log.txt")
    code, _ = adb("pull", PHONE_LOG, tmp)
    text = ""
    if code == 0 and os.path.exists(tmp):
        try:
            with open(tmp, encoding="utf-8", errors="replace") as f:
                text = f.read()
            os.remove(tmp)
        except Exception:
            pass
    return jsonify(log=text)


@app.route("/apps")
def apps():
    ok, _ = device_connected()
    if not ok:
        return jsonify(apps=[])
    code, out = adb("shell", "pm", "list", "packages", "-3")
    pkgs = sorted(l.replace("package:", "").strip() for l in out.splitlines() if l.startswith("package:"))
    return jsonify(apps=pkgs)


if __name__ == "__main__":
    import webbrowser
    print("Админка Автопилота: http://127.0.0.1:5007", flush=True)
    threading.Timer(1.2, lambda: webbrowser.open("http://127.0.0.1:5007")).start()
    app.run(host="127.0.0.1", port=5007, threaded=True)
