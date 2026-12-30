package canteen.host;

import canteen.CanteenApplet;
import canteen.api.Commands;
import com.licel.jcardsim.base.Simulator;
import com.licel.jcardsim.base.SimulatorRuntime;
import javacard.framework.AID;

/** Một thẻ ảo: jCardSim với applet căn tin đã cài sẵn, chưa phát hành. */
final class VirtualCard {

    private final String name;
    /** Mỗi thẻ một SimulatorRuntime riêng: new Simulator() không tham số dùng chung một chip cho mọi thẻ. */
    private final Simulator chip = new Simulator(new SimulatorRuntime());
    /** Đầu đọc đang giữ thẻ này; null là thẻ đang nằm trong khay. */
    private Object holder;

    VirtualCard(String name) {
        this.name = name;
        byte[] aid = Commands.APPLET_AID;
        byte[] parameters = Commands.installParameters();
        chip.installApplet(new AID(aid, (short) 0, (byte) aid.length), CanteenApplet.class,
                parameters, (short) 0, (byte) parameters.length);
    }

    String name() {
        return name;
    }

    synchronized boolean inUse() {
        return holder != null;
    }

    /** Một thẻ chỉ nằm trong một đầu đọc, như thẻ thật. */
    synchronized boolean take(Object reader) {
        if (holder != null && holder != reader) {
            return false;
        }
        holder = reader;
        chip.reset();
        return true;
    }

    synchronized void release(Object reader) {
        if (holder == reader) {
            holder = null;
            chip.reset();
        }
    }

    synchronized void reset() {
        chip.reset();
    }

    synchronized byte[] transmit(byte[] apdu) {
        return chip.transmitCommand(apdu);
    }
}
