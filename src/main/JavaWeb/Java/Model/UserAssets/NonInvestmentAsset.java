package Model.UserAssets;

import Model.Tools.Computing;
import java.util.Date;

public class NonInvestmentAsset implements Asset {

    private int id = 0;

    public int getId() {
        return id;
    }

    public void setId(int id) {
        this.id = id;
    }

    private String currency = null;
    private String assetName = null;
    private String assetType = null;
    private String riskType = null;
    private String amount = "0.00";

    @Override
    public String getCurrency() {
        return currency;
    }

    public String getAssetName() {
        return assetName;
    }

    public String getAssetType() {
        return assetType;
    }

    public String getRiskType() {
        return riskType;
    }

    @Override
    public String getAmount() {
        return amount;
    }

    public void setCurrency(String currency) {
        this.currency = currency;
    }

    public void setAssetName(String assetName) {
        this.assetName = assetName;
    }

    public void setAssetType(String assetType) {
        this.assetType = assetType;
    }

    public void setRiskType(String riskType) {
        this.riskType = riskType;
    }

    public void setAmount(String amount) {
        this.amount = Computing.normalizeStored(amount);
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
