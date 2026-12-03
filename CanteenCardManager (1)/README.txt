CANTEEN CARD MANAGER
====================

1. YEU CAU
- Windows
- Python 3.10+ (nen dung Python 3.12 neu may da cai)
- JCIDE/JCVM dang chay
- Applet StudentCanteenApplet da duoc cai dat tren JCVM
- PC/SC virtual reader hien trong danh sach (vi du: JAVACOS Virtual Contact Reader 0)

2. CAI DAT
Mo CMD/PowerShell tai thu muc CanteenCardManager:

    py -m pip install -r requirements.txt

Neu cai pyscard that bai tren Windows, thu:
    py -m pip install pyscard

pyscard can PC/SC service va driver reader hoat dong.

3. CHAY
    py app.py

Mo trinh duyet:
    http://127.0.0.1:5000

4. SU DUNG
- Bat JCIDE/JCVM truoc.
- Chon reader JAVACOS Virtual Contact Reader 0.
- Bam "Ket noi va chon applet". Backend tu gui SELECT AID:
  11 22 33 44 55 00 00
- Nhap PIN mac dinh 123456 va bam Xac thuc PIN truoc khi doc/sua thong tin.
- Neu the chua khoi tao, nhap 5 truong va bam "Ghi thong tin lan dau".
- Neu the da khoi tao, bam "Doc tu the" de nap thong tin hien co.
- Khi sua, dung chuc nang cap nhat (ban hien tai doc/ghi lan dau; xem ghi chu ben duoi).

5. LUU Y QUAN TRONG
- Website khong dung MySQL. Du lieu duoc ghi vao cac mang persistent trong Java Card applet.
- Disconnect chi ngat ket noi, khong xoa du lieu. Ket noi lai se tu dong SELECT applet.
- Applet INS 01 chi cho phep ghi lan dau. Neu initialized=true, INS 01 tra 6985.
- Applet INS 02 va INS 03 yeu cau PIN da xac thuc.
- INS 03 cap nhat tung truong. Backend co endpoint /api/update-info; giao dien co the bo sung nut sua rieng neu can.
- Applet dang luu byte. Backend encode/decode UTF-8; do dai gioi han la SO BYTE, khong phai so ky tu. Cac truong co dau tieng Viet co the chiem nhieu byte hon.
- Khong nhap ky tu | trong bat ky truong nao vi day la ky tu phan tach cua INS 01.
- Ma quan tri demo trong applet la ADMIN2026. Khong su dung ma nay trong he thong that.
- Khong expose Flask ra mang; app chi bind 127.0.0.1.
- Chua co AES; thong tin tren the dang duoc luu dang byte van ban, chua ma hoa.

6. CAP NHAT THONG TIN DA KHOI TAO
API da co /api/update-info, nhan JSON {"field":"studentName","value":"Tran Van B"}.
Co the bo sung nut "Luu thay doi" tren giao dien. Neu muon, yeu cau tao ban giao dien co chuc nang sua tung truong.
