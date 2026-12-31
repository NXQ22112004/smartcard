package canteen.desktop.service;

import canteen.desktop.data.AuditRepo;
import canteen.desktop.data.CardRepo;
import canteen.desktop.data.DataException;
import canteen.desktop.data.ReportRepo;
import canteen.desktop.data.ReportRepo.CashierTotal;
import canteen.desktop.data.ReportRepo.DayTotal;
import canteen.desktop.data.ReportRepo.ItemTotal;
import canteen.desktop.data.ReportRepo.Summary;
import canteen.desktop.data.StaffRepo.Role;
import canteen.desktop.data.TransactionRepo;
import canteen.desktop.data.TxRow;
import canteen.desktop.service.XlsxWriter.Sheet;
import java.io.IOException;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Báo cáo doanh thu cho phòng quản lý, và biểu đồ chi tiêu cho chủ thẻ. */
public final class ReportService {

    /** {@code days} đủ mọi ngày trong khoảng, ngày không bán thì bằng 0. */
    public record Report(LocalDate from, LocalDate to, Summary summary, List<DayTotal> days, List<ItemTotal> items,
                         List<CashierTotal> cashiers) { }

    private final Access access;
    private final ReportRepo reports;
    private final TransactionRepo transactions;
    private final CardRepo cards;

    ReportService(Access access, ReportRepo reports, TransactionRepo transactions, CardRepo cards) {
        this.access = access;
        this.reports = reports;
        this.transactions = transactions;
        this.cards = cards;
    }

    public Report report(LocalDate from, LocalDate to) {
        access.require(Role.ADMIN);
        return new Report(from, to, reports.summary(from, to), everyDay(reports.revenueByDay(from, to), from, to),
                reports.items(from, to), reports.cashiers(from, to));
    }

    /** Lịch sử đầy đủ trong sổ của chủ thẻ; thẻ chỉ giữ được 10 giao dịch gần nhất. */
    public List<TxRow> history(long cardId, int count) {
        return transactions.ofOwner(cardId, count);
    }

    /** Tổng chi mỗi tuần (thứ Hai đến Chủ nhật) của chủ thẻ, cũ nhất đứng trước. {@code day} là thứ Hai. */
    public List<DayTotal> weeklySpending(long cardId, LocalDate today, int weeks) {
        LocalDate thisMonday = today.minusDays(today.getDayOfWeek().getValue() - 1L);
        LocalDate first = thisMonday.minusWeeks(weeks - 1L);
        int[] sums = new int[weeks];
        for (DayTotal d : reports.spending(cardId, first, today)) {
            sums[(int) (ChronoUnit.DAYS.between(first, d.day()) / 7)] += d.amount();
        }
        List<DayTotal> result = new ArrayList<>();
        for (int w = 0; w < weeks; w++) {
            result.add(new DayTotal(first.plusWeeks(w), sums[w]));
        }
        return result;
    }

    /** Nhật ký hệ thống, mới nhất đứng trước. */
    public List<AuditRepo.Entry> auditLog(int count) {
        access.require(Role.ADMIN);
        return access.audit().latest(count);
    }

    private static List<DayTotal> everyDay(List<DayTotal> sold, LocalDate from, LocalDate to) {
        Map<LocalDate, Integer> byDay = new HashMap<>();
        sold.forEach(d -> byDay.put(d.day(), d.amount()));
        return from.datesUntil(to.plusDays(1)).map(day -> new DayTotal(day, byDay.getOrDefault(day, 0))).toList();
    }

    /** Xuất ra Excel, bốn trang. Tiền ghi bằng đồng, dạng số để cộng tiếp được. */
    public void export(Report r, Path file) {
        access.require(Role.ADMIN);
        List<List<Object>> days = table("Ngày", "Doanh thu (đ)");
        r.days().forEach(d -> days.add(List.of(d.day().format(ProfileForm.DATE), d.amount() * 1000L)));
        List<List<Object>> items = table("Món", "Số lượng", "Tiền (đ)");
        r.items().forEach(i -> items.add(List.of(i.name(), i.qty(), i.amount() * 1000L)));
        List<List<Object>> shifts = table("Ngày", "Thu ngân", "Số hóa đơn", "Tiền (đ)");
        r.cashiers().forEach(c -> shifts.add(List.of(c.day().format(ProfileForm.DATE), c.cashier(), c.orders(),
                c.amount() * 1000L)));
        List<List<Object>> all = table("Số", "Ngày", "Mã thẻ", "Chủ thẻ", "Loại", "Tiền (đ)", "Số dư sau (đ)",
                "Counter thẻ", "Chữ ký thẻ");
        Map<Long, String> owners = new HashMap<>();
        for (TxRow t : transactions.between(r.from(), r.to())) {
            String owner = owners.computeIfAbsent(t.cardId(), id -> cards.find(id).orElseThrow().fullName());
            all.add(List.of(t.id(), t.day().format(ProfileForm.DATE), Long.toString(t.cardId()), owner, t.type().label(),
                    (t.type().addsMoney() ? 1000L : -1000L) * t.amount(), t.balance() * 1000L, t.counter(),
                    t.signed() ? "có" : "lấy lại từ thẻ"));
        }
        try {
            XlsxWriter.write(file, List.of(new Sheet("Doanh thu", List.of(14, 18), days),
                    new Sheet("Món", List.of(26, 12, 18), items), new Sheet("Thu ngân", List.of(14, 20, 14, 18), shifts),
                    new Sheet("Giao dịch", List.of(8, 14, 22, 26, 18, 16, 18, 14, 18), all)));
        } catch (IOException e) {
            throw new DataException("Không ghi được file " + file + ". File có đang mở trong Excel không? ("
                    + e.getMessage() + ")", e);
        }
    }

    private static List<List<Object>> table(Object... header) {
        List<List<Object>> rows = new ArrayList<>();
        rows.add(List.of(header));
        return rows;
    }
}
