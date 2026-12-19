package DatabaseService.Model.Controller.InflationRatesData;

import static DatabaseService.Model.Controller.InflationRatesData.OfficialPrices.*;

import org.w3c.dom.*;

import java.io.*;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import java.util.zip.ZipInputStream;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;

/** Read only the published ABS Data1 series. Never run formulas or follow workbook links. */
final class AbsPrices {
    private AbsPrices() {}

    private static Document xml(byte[] bytes) throws Exception {
        var factory = DocumentBuilderFactory.newInstance();
        factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
        factory.setXIncludeAware(false);
        factory.setExpandEntityReferences(false);
        return factory.newDocumentBuilder().parse(new ByteArrayInputStream(bytes));
    }

    static void read(byte[] body, Feed feed, Map<YearMonth, BigDecimal> values) throws Exception {
        Map<String, Document> parts = new HashMap<>();
        try (var zip = new ZipInputStream(new ByteArrayInputStream(body))) {
            int remaining = MAX_BYTES, count = 0;
            for (var entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
                check(++count <= 100);
                byte[] bytes = zip.readNBytes(remaining + 1);
                remaining -= bytes.length;
                check(remaining >= 0);
                String key = entry.getName();
                if (Set.of("xl/workbook.xml", "xl/sharedStrings.xml", "xl/worksheets/sheet2.xml")
                        .contains(key)) check(parts.put(key, xml(bytes)) == null);
            }
        }
        var sheets = parts.get("xl/workbook.xml").getElementsByTagName("sheet");
        check("Data1".equals(((Element) sheets.item(1)).getAttribute("name")));
        var strings = parts.get("xl/sharedStrings.xml").getElementsByTagName("si");
        var cells = parts.get("xl/worksheets/sheet2.xml").getElementsByTagName("c");
        String id = feed == Feed.AUD ? "A130393721F" : "A128478318V";
        Map<String, String> data = new LinkedHashMap<>();
        String column = null;
        for (int i = 0; i < cells.getLength(); i++) {
            Element cell = (Element) cells.item(i);
            String ref = cell.getAttribute("r");
            if (cell.getElementsByTagName("v").getLength() == 0) continue;
            String v = cell.getElementsByTagName("v").item(0).getTextContent();
            if ("s".equals(cell.getAttribute("t")))
                v = strings.item(Integer.parseInt(v)).getTextContent();
            check(data.put(ref, v) == null);
            if (v.equals(id)) {
                check(column == null && ref.matches("[A-Z]{1,3}10"));
                column = ref.substring(0, ref.length() - 2);
            }
        }
        check(
                column != null
                        && data.get(column + "1")
                                .equals(
                                        "Percentage Change from Corresponding Month of Previous"
                                            + " Year ;  All groups CPI ;  Australia ;"));
        for (int row = 11; data.containsKey("A" + row); row++) {
            LocalDate date =
                    LocalDate.of(1899, 12, 30).plusDays(Integer.parseInt(data.get("A" + row)));
            check(date.getDayOfMonth() == 1);
            YearMonth m = YearMonth.from(date);
            if (inScope(feed, m)) {
                String raw = data.get(column + row);
                check(raw.matches("-?[0-9]{1,3}(\\.[0-9]{1,18})?"));
                BigDecimal exact = new BigDecimal(raw);
                var rounded = exact.setScale(1, java.math.RoundingMode.HALF_UP);
                // Excel stores binary floats. Reject any substantive change in precision.
                check(
                        rounded.subtract(exact).abs().compareTo(new BigDecimal("0.000000000001"))
                                < 0);
                put(values, m, rounded.toPlainString());
            }
        }
    }
}
