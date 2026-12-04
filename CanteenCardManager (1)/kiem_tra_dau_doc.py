# Kiem tra dau doc: Windows co thay the trong dau doc khong, ket noi duoc theo giao thuc nao.
# Chay: py kiem_tra_dau_doc.py   (giu JCIDE dang chay Debug, tat trang web truoc)
from smartcard.scard import *

AID_SELECT = [0x00, 0xA4, 0x04, 0x00, 0x07, 0x11, 0x22, 0x33, 0x44, 0x55, 0x00, 0x00]


def loi(rv):
    return "%s (0x%08X)" % (SCardGetErrorMessage(rv), rv & 0xFFFFFFFF)


rv, ctx = SCardEstablishContext(SCARD_SCOPE_USER)
if rv:
    raise SystemExit("Khong mo duoc dich vu Smart Card cua Windows: " + loi(rv))
rv, ds = SCardListReaders(ctx, [])
if rv or not ds:
    raise SystemExit("Khong thay dau doc nao.")

rv, states = SCardGetStatusChange(ctx, 0, [(r, SCARD_STATE_UNAWARE) for r in ds])
for r, ev, atr in states:
    print("=" * 60)
    print("Dau doc:", r)
    if ev & SCARD_STATE_PRESENT:
        print("  The: CO the trong dau doc. ATR =", " ".join("%02X" % b for b in atr))
    elif ev & SCARD_STATE_EMPTY:
        print("  The: KHONG co the (dau doc trong).")
    else:
        print("  The: khong ro trang thai (ma 0x%X)." % ev)
    if ev & SCARD_STATE_INUSE:
        print("  Luu y: dang co chuong trinh khac giu dau doc nay.")
    for ten, p in (("T=0", SCARD_PROTOCOL_T0), ("T=1", SCARD_PROTOCOL_T1),
                   ("T=0 hoac T=1", SCARD_PROTOCOL_T0 | SCARD_PROTOCOL_T1)):
        rv, h, proto = SCardConnect(ctx, r, SCARD_SHARE_SHARED, p)
        if rv:
            print("  Ket noi %-13s: LOI - %s" % (ten, loi(rv)))
            continue
        pci = SCARD_PCI_T0 if proto == SCARD_PROTOCOL_T0 else SCARD_PCI_T1
        rv, resp = SCardTransmit(h, pci, AID_SELECT)
        if rv:
            kq = "gui lenh chon applet LOI - " + loi(rv)
        else:
            kq = "chon applet tra ve SW = " + " ".join("%02X" % b for b in resp[-2:])
        print("  Ket noi %-13s: OK, %s" % (ten, kq))
        SCardDisconnect(h, SCARD_LEAVE_CARD)
SCardReleaseContext(ctx)
input("\nChup man hinh nay gui lai, roi bam Enter de dong.")
