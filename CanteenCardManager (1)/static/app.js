const $ = id => document.getElementById(id);
let toastTimer;
function notify(message){const t=$("toast");t.textContent=message;t.classList.add("show");clearTimeout(toastTimer);toastTimer=setTimeout(()=>t.classList.remove("show"),3200)}
function log(message,ok=true){const box=$("log");const empty=box.querySelector(".log-empty");if(empty)empty.remove();const row=document.createElement("div");row.className="log-item "+(ok?"ok":"err");const time=document.createElement("span");time.className="time";time.textContent=new Date().toLocaleTimeString("vi-VN");const msg=document.createElement("span");msg.className="message";msg.textContent=message;row.append(time,msg);box.prepend(row)}
async function api(url,body){const opt=body===undefined?{}:{method:"POST",headers:{"Content-Type":"application/json"},body:JSON.stringify(body)};const r=await fetch(url,opt);const data=await r.json();if(!r.ok||data.error)throw new Error(data.error||"Có lỗi xảy ra");return data}
async function action(label,fn){try{const d=await fn();log(d.message||label,true);notify(d.message||"Thành công");await refreshStatus();return d}catch(e){log(label+": "+e.message,false);notify(e.message);throw e}}
async function loadReaders(){try{const d=await api("/api/readers");const s=$("readerSelect");s.innerHTML="";if(!d.readers.length){s.add(new Option("Không tìm thấy đầu đọc PC/SC",""));return}d.readers.forEach(r=>s.add(new Option(r,r)))}catch(e){$("readerSelect").innerHTML='<option value="">Không đọc được danh sách đầu đọc</option>';notify(e.message)}}
async function refreshStatus(){try{const s=await api("/api/status");$("dot").classList.toggle("on",s.connected);$("connectionText").textContent=s.connected?"Đã kết nối":"Chưa kết nối";$("sReader").textContent=s.reader||"Chưa kết nối";$("sInit").textContent=s.connected?(s.initialized?"Đã khởi tạo":"Chưa khởi tạo"):"—";$("sPin").textContent=s.connected?(s.pin_validated?"Đã xác thực":"Chưa xác thực"):"—";$("sTries").textContent=s.connected?s.tries:"—";$("sBlocked").textContent=s.connected?(s.blocked||s.pin_blocked?"Đã khóa":"Bình thường"):"—"}catch(e){$("connectionText").textContent="Lỗi kết nối";$("dot").classList.remove("on");log("Đọc trạng thái: "+e.message,false)}}
$("refreshReaders").onclick=loadReaders;
$("connectBtn").onclick=()=>action("Kết nối",()=>api("/api/connect",{reader:$("readerSelect").value}));
$("disconnectBtn").onclick=()=>action("Ngắt kết nối",()=>api("/api/disconnect"));
$("statusBtn").onclick=refreshStatus;
$("clearLog").onclick=()=>$("log").innerHTML='<div class="log-empty">Chưa có thao tác nào.</div>';
$("infoForm").onsubmit=async e=>{e.preventDefault();const form=new FormData(e.target);const data=Object.fromEntries(form.entries());try{await action("Ghi thông tin",()=>api("/api/set-info",data))}catch(_){}};
$("readBtn").onclick=async()=>{try{const d=await action("Đọc thông tin",()=>api("/api/read-info",{}));for(const [k,v] of Object.entries(d.info))$("infoForm").elements[k].value=v}catch(_){}};
$("pinForm").onsubmit=async e=>{e.preventDefault();const pin=new FormData(e.target).get("pin");try{await action("Xác thực PIN",()=>api("/api/verify-pin",{pin}));e.target.reset()}catch(_){}};
$("changePinForm").onsubmit=async e=>{e.preventDefault();const d=Object.fromEntries(new FormData(e.target).entries());try{await action("Đổi PIN",()=>api("/api/change-pin",d));e.target.reset()}catch(_){}};
$("unblockForm").onsubmit=async e=>{e.preventDefault();const adminKey=new FormData(e.target).get("adminKey");try{await action("Mở khóa",()=>api("/api/unblock",{adminKey}));e.target.reset()}catch(_){}};
loadReaders();refreshStatus();
