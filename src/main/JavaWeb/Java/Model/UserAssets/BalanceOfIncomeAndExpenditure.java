package Model.UserAssets;

import Model.Tools.Computing;
import java.util.Date;

public class BalanceOfIncomeAndExpenditure {

    private int ID = 0;

    public int getID() {
        return ID;
    }

    public void setID(int ID) {
        this.ID = ID;
    }

    private String type = null;
    private String platform = null;
    private String name = null;
    private String amount = null;
    private String currency = null;

    public String getType() {
        return type;
    }

    public String getPlatform() {
        return platform;
    }

    public String getName() {
        return name;
    }

    public String getAmount() {
        return amount;
    }

    public String getCurrency() {
        return currency;
    }

    public void setType(String type) {
        this.type = type;
    }

    public void setPlatform(String platform) {
        this.platform = platform;
    }

    public void setName(String name) {
        this.name = name;
    }

    public void setAmount(String amount) {
        this.amount = Computing.normalizeStored(amount);
    }

    public void setCurrency(String currency) {
        this.currency = currency;
    }

    private Date date = null;

    public Date getDate() {
        return date;
    }

    public void setDate(Date date) {
        this.date = date;
    }

    private int dateOfMonth = 0, monthOfYear = 0, year = 0;

    public int getDateOfMonth() {
        return dateOfMonth;
    }

    public int getMonthOfYear() {
        return monthOfYear;
    }

    public int getYear() {
        return year;
    }

    public void setDateOfMonth(int dateOfMonth) {
        this.dateOfMonth = dateOfMonth;
    }

    public void setMonthOfYear(int monthOfYear) {
        this.monthOfYear = monthOfYear;
    }

    public void setYear(int year) {
        this.year = year;
    }
}
