package Model.Tools;

import java.text.SimpleDateFormat;
import java.util.Date;

public class DateFormat {

    private static final ThreadLocal<SimpleDateFormat> DATE_FORMAT =
            ThreadLocal.withInitial(() -> new SimpleDateFormat("yyyy-MM-dd"));

    public static Date setDate(String date) {
        if (date == null || date.trim().isEmpty()) {
            return null;
        }
        try {
            return DATE_FORMAT.get().parse(date);
        } catch (Exception exception) {
            System.out.println(exception.getMessage() + " (Model/Tools/DateFormate.java)");
        }
        return null;
    }

    public static String setToString(Date date) {
        if (date != null) {
            return DATE_FORMAT.get().format(date);
        }
        return null;
    }
}
