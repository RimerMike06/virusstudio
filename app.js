const $=id=>document.getElementById(id);
const starter='// Добро пожаловать в Virus Studio\n// Создай проект и начни писать код.\n\nfun main() {\n    println("Hello, Virus Studio!")\n}';
let files={'main.kt':starter,'README.md':'# Мой проект\n\nСоздано в Virus Studio Mobile.\n'};
let active='main.kt', deferredInstall=null, history=[];
const editor=$('editor');
function lang(name){let ext=name.split('.').pop().toLowerCase();return ({kt:'KOTLIN',kts:'KOTLIN',java:'JAVA',js:'JAVASCRIPT',ts:'TYPESCRIPT',py:'PYTHON',html:'HTML',css:'CSS',json:'JSON',md:'MARKDOWN'})[ext]||ext.toUpperCase()}
function persist(){try{localStorage.setItem('virusStudioFiles',JSON.stringify(files));localStorage.setItem('virusStudioActive',active)}catch(e){}}
function renderFiles(){let strip=$('fileStrip');strip.innerHTML='';Object.keys(files).forEach(name=>{let b=document.createElement('button');b.className='file-tab'+(name===active?' active':'');b.textContent=name;b.onclick=()=>switchFile(name);strip.append(b)})}
function switchFile(name){if(!(name in files))return;active=name;editor.value=files[name];$('activeFile').textContent=name;$('fileLang').textContent=lang(name);renderFiles();persist();$('saveState').textContent='Локально сохранено'}
function log(msg){$('consoleOutput').textContent=msg}
editor.addEventListener('input',()=>{files[active]=editor.value;persist();$('saveState').textContent='Изменения сохранены локально';$('lineInfo').textContent='Строка '+(editor.value.slice(0,editor.selectionStart).split('\n').length)});
$('newFileBtn').onclick=()=>$('newFileDialog').showModal();
$('createFile').onclick=()=>{let name=$('newFileName').value.trim();if(!name)return;if(files[name]!==undefined){alert('Файл с таким именем уже существует');return}files[name]='';switchFile(name);$('newFileDialog').close();log('Создан файл '+name)};
$('saveBtn').onclick=()=>{let blob=new Blob([files[active]],{type:'text/plain;charset=utf-8'});let a=document.createElement('a');a.href=URL.createObjectURL(blob);a.download=active;a.click();URL.revokeObjectURL(a.href);log('Файл '+active+' скачан')};
$('openBtn').onclick=()=>$('fileInput').click();
$('fileInput').onchange=async e=>{let f=e.target.files[0];if(!f)return;files[f.name]=await f.text();switchFile(f.name);log('Открыт '+f.name);e.target.value=''};
$('clearConsole').onclick=()=>log('Консоль очищена.');
function config(){return JSON.parse(localStorage.getItem('virusStudioAI')||'{}')}
function openSettings(){let c=config();$('cfgName').value=c.name||'Мой ИИ';$('cfgUrl').value=c.url||'';$('cfgModel').value=c.model||'';$('cfgKey').value=c.key||'';$('settingsDialog').showModal()}
$('settingsBtn').onclick=$('assistantSettings').onclick=openSettings;
$('testSave').onclick=()=>{let c={name:$('cfgName').value.trim()||'Мой ИИ',url:$('cfgUrl').value.trim(),model:$('cfgModel').value.trim(),key:$('cfgKey').value.trim()};if(c.url&&!/^https:\/\//i.test(c.url)){alert('Для API нужен HTTPS URL.');return}localStorage.setItem('virusStudioAI',JSON.stringify(c));$('assistantName').textContent=c.name;$('aiStatus').textContent=c.url&&c.model&&c.key?'Настройки сохранены':'Заполни URL, модель и ключ';$('settingsDialog').close();log('Настройки ИИ сохранены на устройстве.')};
document.querySelectorAll('[data-close]').forEach(b=>b.onclick=()=>b.closest('dialog').close());
function addBubble(text,who){let d=document.createElement('div');d.className='bubble '+who;d.textContent=text;$('chatLog').append(d);$('chatLog').scrollTop=$('chatLog').scrollHeight}
$('attachCode').onclick=()=>{$('prompt').value+=($('prompt').value?'\\n\\n':'')+'Текущий файл '+active+':\\n```\\n'+editor.value+'\\n```';$('prompt').focus()};
async function askAI(text){let c=config();if(!c.url||!c.model||!c.key){addBubble('Сначала открой ⚙ и укажи API URL, модель и ключ своего ИИ. Можно подключить совместимый API или свой сервер.', 'assistant');return}history.push({role:'user',content:text});$('aiStatus').textContent='ИИ отвечает…';try{let response=await fetch(c.url,{method:'POST',headers:{'Content-Type':'application/json','Authorization':'Bearer '+c.key},body:JSON.stringify({model:c.model,messages:[{role:'system',content:'Ты помощник разработчика в мобильной IDE Virus Studio. Отвечай по-русски, кратко и практично. Если предлагаешь код, указывай имя файла.'},...history.slice(-12)]})});if(!response.ok)throw new Error('HTTP '+response.status+' — проверь URL, ключ и доступ модели');let data=await response.json();let answer=data.choices?.[0]?.message?.content||'ИИ вернул пустой ответ.';history.push({role:'assistant',content:answer});addBubble(answer,'assistant');$('aiStatus').textContent='Ответ получен'}catch(err){addBubble('Не удалось связаться с ИИ: '+err.message,'assistant');$('aiStatus').textContent='Ошибка подключения'}}
$('chatForm').onsubmit=e=>{e.preventDefault();let t=$('prompt').value.trim();if(!t)return;$('prompt').value='';addBubble(t,'user');askAI(t)};
$('aiExplain').onclick=()=>{let t='Объясни простыми словами, что делает этот код, и укажи важные части:\\nФайл '+active+'\\n```\\n'+editor.value+'\\n```';addBubble('Объясни мой код','user');askAI(t)};
$('aiFix').onclick=()=>{let t='Проверь код на ошибки. Объясни проблемы и предложи исправленную версию. Файл '+active+':\\n```\\n'+editor.value+'\\n```';addBubble('Найди ошибки в коде','user');askAI(t)};
document.querySelectorAll('.nav-item[data-view]').forEach(b=>b.onclick=()=>{document.querySelectorAll('.nav-item').forEach(x=>x.classList.remove('selected'));b.classList.add('selected');(b.dataset.view==='assistant'?$ ('assistantPanel'):$('editor')).scrollIntoView({behavior:'smooth',block:'start'})});
$('installBtn').onclick=async()=>{if(deferredInstall){deferredInstall.prompt();deferredInstall=null}else alert('В Chrome нажми меню ⋮ → Установить приложение или Добавить на главный экран.')};
window.addEventListener('beforeinstallprompt',e=>{e.preventDefault();deferredInstall=e});
if('serviceWorker'in navigator)window.addEventListener('load',()=>navigator.serviceWorker.register('./sw.js').catch(()=>{}));
try{let saved=JSON.parse(localStorage.getItem('virusStudioFiles')||'null');if(saved&&typeof saved==='object')files=saved;let last=localStorage.getItem('virusStudioActive');if(last&&files[last]!==undefined)active=last}catch(e){}
let c=config();if(c.name)$('assistantName').textContent=c.name;if(c.url&&c.model&&c.key)$('aiStatus').textContent='Настройки ИИ готовы';
switchFile(active);
