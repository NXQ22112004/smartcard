package canteen.desktop.service;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Ghi file Excel (.xlsx) đơn giản: vài trang, dòng đầu in đậm. File .xlsx thật ra là một file zip chứa XML,
 * nên không cần kéo thêm thư viện Apache POI nặng hàng chục MB.
 */
final class XlsxWriter {

    /** Ô là số ({@link Number}) thì ghi dạng số để Excel cộng được, còn lại ghi dạng chữ. */
    record Sheet(String name, List<Integer> widths, List<List<Object>> rows) { }

    private static final String HEAD = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n";
    private static final String MAIN = "http://schemas.openxmlformats.org/spreadsheetml/2006/main";
    private static final String DOC_REL = "http://schemas.openxmlformats.org/officeDocument/2006/relationships";
    private static final String PKG_REL = "http://schemas.openxmlformats.org/package/2006/relationships";
    private static final String TYPE = "application/vnd.openxmlformats-officedocument.spreadsheetml.";

    private XlsxWriter() { }

    static void write(Path file, List<Sheet> sheets) throws IOException {
        try (OutputStream out = Files.newOutputStream(file); ZipOutputStream zip = new ZipOutputStream(out)) {
            StringBuilder types = new StringBuilder(HEAD + "<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/"
                    + "content-types\"><Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package."
                    + "relationships+xml\"/><Default Extension=\"xml\" ContentType=\"application/xml\"/>"
                    + "<Override PartName=\"/xl/workbook.xml\" ContentType=\"" + TYPE + "sheet.main+xml\"/>"
                    + "<Override PartName=\"/xl/styles.xml\" ContentType=\"" + TYPE + "styles+xml\"/>");
            StringBuilder book = new StringBuilder(HEAD + "<workbook xmlns=\"" + MAIN + "\" xmlns:r=\"" + DOC_REL
                    + "\"><sheets>");
            StringBuilder links = new StringBuilder(HEAD + "<Relationships xmlns=\"" + PKG_REL + "\">");
            for (int i = 1; i <= sheets.size(); i++) {
                Sheet sheet = sheets.get(i - 1);
                put(zip, "xl/worksheets/sheet" + i + ".xml", xml(sheet));
                types.append("<Override PartName=\"/xl/worksheets/sheet").append(i).append(".xml\" ContentType=\"")
                        .append(TYPE).append("worksheet+xml\"/>");
                book.append("<sheet name=\"").append(escape(sheet.name())).append("\" sheetId=\"").append(i)
                        .append("\" r:id=\"rId").append(i).append("\"/>");
                links.append("<Relationship Id=\"rId").append(i).append("\" Type=\"").append(DOC_REL)
                        .append("/worksheet\" Target=\"worksheets/sheet").append(i).append(".xml\"/>");
            }
            put(zip, "xl/workbook.xml", book.append("</sheets></workbook>").toString());
            put(zip, "xl/_rels/workbook.xml.rels", links.append("<Relationship Id=\"rIdStyles\" Type=\"").append(DOC_REL)
                    .append("/styles\" Target=\"styles.xml\"/></Relationships>").toString());
            put(zip, "xl/styles.xml", STYLES);
            put(zip, "_rels/.rels", HEAD + "<Relationships xmlns=\"" + PKG_REL + "\"><Relationship Id=\"rId1\" Type=\""
                    + DOC_REL + "/officeDocument\" Target=\"xl/workbook.xml\"/></Relationships>");
            put(zip, "[Content_Types].xml", types.append("</Types>").toString());
        }
    }

    /** Kiểu 0: chữ thường. Kiểu 1: tiêu đề in đậm. Kiểu 2: số có dấu phân cách nghìn. */
    private static final String STYLES = HEAD + "<styleSheet xmlns=\"" + MAIN + "\"><fonts count=\"2\"><font><sz val=\"11\"/>"
            + "<name val=\"Calibri\"/></font><font><b/><sz val=\"11\"/><name val=\"Calibri\"/></font></fonts>"
            + "<fills count=\"2\"><fill><patternFill patternType=\"none\"/></fill><fill><patternFill patternType=\"gray125\"/>"
            + "</fill></fills><borders count=\"1\"><border><left/><right/><top/><bottom/><diagonal/></border></borders>"
            + "<cellStyleXfs count=\"1\"><xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\"/></cellStyleXfs>"
            + "<cellXfs count=\"3\"><xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\" xfId=\"0\"/>"
            + "<xf numFmtId=\"0\" fontId=\"1\" fillId=\"0\" borderId=\"0\" xfId=\"0\" applyFont=\"1\"/>"
            + "<xf numFmtId=\"3\" fontId=\"0\" fillId=\"0\" borderId=\"0\" xfId=\"0\" applyNumberFormat=\"1\"/></cellXfs>"
            + "<cellStyles count=\"1\"><cellStyle name=\"Normal\" xfId=\"0\" builtinId=\"0\"/></cellStyles></styleSheet>";

    private static String xml(Sheet sheet) {
        StringBuilder x = new StringBuilder(HEAD + "<worksheet xmlns=\"" + MAIN + "\"><sheetViews><sheetView "
                + "workbookViewId=\"0\"><pane ySplit=\"1\" topLeftCell=\"A2\" activePane=\"bottomLeft\" state=\"frozen\"/>"
                + "</sheetView></sheetViews><cols>");
        for (int c = 1; c <= sheet.widths().size(); c++) {
            x.append("<col min=\"").append(c).append("\" max=\"").append(c).append("\" width=\"")
                    .append(sheet.widths().get(c - 1)).append("\" customWidth=\"1\"/>");
        }
        x.append("</cols><sheetData>");
        for (int r = 1; r <= sheet.rows().size(); r++) {
            x.append("<row r=\"").append(r).append("\">");
            List<Object> row = sheet.rows().get(r - 1);
            for (int c = 0; c < row.size(); c++) {
                String at = (char) ('A' + c) + Integer.toString(r);
                Object value = row.get(c);
                if (value instanceof Number) {
                    x.append("<c r=\"").append(at).append("\" s=\"2\"><v>").append(value).append("</v></c>");
                } else {
                    x.append("<c r=\"").append(at).append(r == 1 ? "\" s=\"1\"" : "\"")
                            .append(" t=\"inlineStr\"><is><t xml:space=\"preserve\">")
                            .append(escape(String.valueOf(value))).append("</t></is></c>");
                }
            }
            x.append("</row>");
        }
        return x.append("</sheetData></worksheet>").toString();
    }

    private static String escape(String text) {
        return text.replaceAll("[\\x00-\\x08\\x0B\\x0C\\x0E-\\x1F]", "").replace("&", "&amp;").replace("<", "&lt;")
                .replace(">", "&gt;").replace("\"", "&quot;");
    }

    private static void put(ZipOutputStream zip, String name, String content) throws IOException {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(content.getBytes(StandardCharsets.UTF_8));
        zip.closeEntry();
    }
}
