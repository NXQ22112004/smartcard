CANTEEN CARD MANAGER
====================

Huong dan day du (co dau): xem file README.md o thu muc goc cua kho.

1. CHUAN BI
- JCIDE: Tool > IDE Option > tick "Enable PCSC interface".
- Mo project StudentCanteenCard, bam Build roi Debug. Giu JCIDE dang chay.

2. CAI THU VIEN (lan dau, hoac khi requirements.txt thay doi)
    py -m pip install -r requirements.txt

3. CHAY
    py app.py
Mo trinh duyet: http://127.0.0.1:5000
Chon dau doc "JAVACOS Virtual Contact Reader 0", bam "Ket noi va chon applet".

4. LUU Y
- Khong con PIN mac dinh 123456 va ma ADMIN2026.
- Khi phat hanh, chu the tu dat PIN 6 so; phan mem cap PUK 8 so, chi hien MOT lan.
- Sai PIN 3 lan: the khoa. Mo khoa bang PUK + PIN moi. Sai PUK 5 lan: the vo hieu.
- Ho so 112 byte va anh JPEG <= 8 KB duoc ghi tren the. Ten co dau tinh theo SO BYTE UTF-8.
- Flask chi mo tren 127.0.0.1, khong mo ra mang.
- Neu khong ket noi duoc: chay "py kiem_tra_dau_doc.py" de xem Windows co thay the ao khong.
