package Model.UserAssets;

import Model.Tools.Computing;
import java.util.Date;

public class InvestmentAsset implements Asset {

    private int id = 0;

    public int getId() {
        return id;
    }

    public void setId(int id) {
        this.id = id;
    }

    private String investmentAmount = "0.00";
    private String cashWithdrawal = "0.00";
    private String buyInAmount = "0.00";
    private String amountSold = "0.00";
    private String managementFee = "0.00";
    private String handlingFee = "0.00";
    private String realTimeAmount = "0.00";

    public String getInvestmentAmount() {
        return investmentAmount;
    }

    public String getCashWithdrawal() {
        return cashWithdrawal;
    }

    public String getBuyInAmount() {
        return buyInAmount;
    }

    public String getAmountSold() {
        return amountSold;
    }

    public String getManagementFee() {
        return managementFee;
    }

    public String getHandlingFee() {
        return handlingFee;
    }

    public String getRealTimeAmount() {
        return realTimeAmount;
    }

    @Override
    public String getAmount() {
        return getRealTimeAmount();
    }

    public void setInvestmentAmount(String investmentAmount) {
        this.investmentAmount = Computing.normalizeStored(investmentAmount);
    }

    public void setCashWithdrawal(String cashWithdrawal) {
        this.cashWithdrawal = Computing.normalizeStored(cashWithdrawal);
    }

    public void setBuyInAmount(String buyInAmount) {
        this.buyInAmount = Computing.normalizeStored(buyInAmount);
    }

    public void setAmountSold(String amountSold) {
        this.amountSold = Computing.normalizeStored(amountSold);
    }

    public void setManagementFee(String managementFee) {
        this.managementFee = Computing.normalizeStored(managementFee);
    }

    public void setHandlingFee(String handlingFee) {
        this.handlingFee = Computing.normalizeStored(handlingFee);
    }

    public void setRealTimeAmount(String realTimeAmount) {
        this.realTimeAmount = Computing.normalizeStored(realTimeAmount);
    }

    /** Current account value includes cash; buys, sales and already-paid fees must not be counted twice. */
    public String getEarnings() {
        return Computing.sum(
                Computing.subtract(realTimeAmount, investmentAmount),
                cashWithdrawal,
                initialEarnings);
    }

    public String getUninvestedAmount() {
        String balance = Computing.subtract(investmentAmount, cashWithdrawal);
        balance = Computing.subtract(balance, managementFee);
        balance = Computing.subtract(balance, handlingFee);
        balance = Computing.subtract(balance, buyInAmount);
        return Computing.add(balance, amountSold);
    }

    private Date date = null;

    public Date getDate() {
        return date;
    }

    public void setDate(Date date) {
        this.date = date;
    }

    private String initialEarnings = "0.00";

    public String getInitialEarnings() {
        return initialEarnings;
    }

    public void setInitialEarnings(String initialEarnings) {
        this.initialEarnings = Computing.normalizeStored(initialEarnings);
    }

    private String investmentPlatform = null;
    private String riskType = null;
    private String investmentType = null;
    private String currency = null;

    public String getInvestmentPlatform() {
        return investmentPlatform;
    }

    public String getRiskType() {
        return riskType;
    }

    public String getInvestmentType() {
        return investmentType;
    }

    @Override
    public String getCurrency() {
        return currency;
    }

    public void setInvestmentPlatform(String investmentPlatform) {
        this.investmentPlatform = investmentPlatform;
    }

    public void setRiskType(String riskType) {
        this.riskType = riskType;
    }

    public void setInvestmentType(String investmentType) {
        this.investmentType = investmentType;
    }

    public void setCurrency(String currency) {
        this.currency = currency;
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
