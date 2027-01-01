package Model.Tools;

import java.time.Year;
import java.util.Calendar;

// Shared clock values for all users.
public class CurrentTime {

    private static String dayOfWeek = null, monthOfYear = null;

    public static String getDayOfWeek() {
        return dayOfWeek;
    }

    public static String getMonthOfYear() {
        return monthOfYear;
    }

    private static int dateOfMonth = 0,
            hourOfDay = 0,
            minuteOfHour = 0,
            secondOfMinute = 0,
            year = 0;

    public static int getDateOfMonth() {
        return dateOfMonth;
    }

    public static int getHourOfDay() {
        return hourOfDay;
    }

    public static int getMinuteOfHour() {
        return minuteOfHour;
    }

    public static int getSecondOfMinute() {
        return secondOfMinute;
    }

    public static int getYear() {
        return year;
    }

    public static void getCurrentTimeInformation() {
        Calendar calendar = Calendar.getInstance();

        String timestamp = calendar.getTime().toString();
        String[] dateParts = timestamp.split(" ");
        String timeOfDay = dateParts[3];
        String[] timeParts = timeOfDay.split(":");

        dayOfWeek = dateParts[0];
        monthOfYear = dateParts[1];
        dateOfMonth = Integer.parseInt(dateParts[2]);
        hourOfDay = Integer.parseInt(timeParts[0]);
        minuteOfHour = Integer.parseInt(timeParts[1]);
        secondOfMinute = Integer.parseInt(timeParts[2]);
        year = Integer.parseInt(dateParts[5]);
    }

    public static int calculatePositionInTheYearToday_value() {
        getCurrentTimeInformation();

        int dayOfYear = 0, daysInFebruary;

        boolean isLeap = Year.of(CurrentTime.getYear()).isLeap();
        if (isLeap) {
            daysInFebruary = 29;
        } else {
            daysInFebruary = 28;
        }

        switch (monthOfYear) {
            case "Jan" -> dayOfYear = dateOfMonth;
            case "Feb" -> dayOfYear = 31 + dateOfMonth;
            case "Mar" -> dayOfYear = 31 + daysInFebruary + dateOfMonth;
            case "Apr" -> dayOfYear = 62 + daysInFebruary + dateOfMonth;
            case "May" -> dayOfYear = 92 + daysInFebruary + dateOfMonth;
            case "Jun" -> dayOfYear = 123 + daysInFebruary + dateOfMonth;
            case "Jul" -> dayOfYear = 153 + daysInFebruary + dateOfMonth;
            case "Aug" -> dayOfYear = 184 + daysInFebruary + dateOfMonth;
            case "Sep" -> dayOfYear = 215 + daysInFebruary + dateOfMonth;
            case "Oct" -> dayOfYear = 245 + daysInFebruary + dateOfMonth;
            case "Nov" -> dayOfYear = 276 + daysInFebruary + dateOfMonth;
            case "Dec" -> dayOfYear = 306 + daysInFebruary + dateOfMonth;
            default -> System.out.println("货币种类出现遗漏或数据错乱!");
        }
        return dayOfYear;
    }
}
