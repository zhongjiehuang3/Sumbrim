package Controller.AssetsData.InvestmentAsset.AddAsset;

import Model.Tools.Computing;

public class Command {

    private String investmentPlatform = null;
    private String investmentType = null;
    private String riskType = null;
    private String investmentAmount = null;
    private String cashWithdrawal = null;
    private String buyInAmount = null;
    private String amountSold = null;
    private String managementFee = null;
    private String handlingFee = null;
    private String realTimeAmount = null;
    private String currency = null;
    private String initialEarnings = null;

    public String getInvestmentPlatform() {
        return investmentPlatform;
    }

    public String getInvestmentType() {
        return investmentType;
    }

    public String getRiskType() {
        return riskType;
    }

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

    public String getCurrency() {
        return currency;
    }

    public String getInitialEarnings() {
        return initialEarnings;
    }

    void setInvestmentPlatform(String investmentPlatform) {
        this.investmentPlatform = investmentPlatform;
    }

    void setInvestmentType(String investmentType) {
        this.investmentType = investmentType;
    }

    void setRiskType(String riskType) {
        this.riskType = riskType;
    }

    void setInvestmentAmount(String investmentAmount) {
        this.investmentAmount = investmentAmount;
    }

    void setCashWithdrawal(String cashWithdrawal) {
        this.cashWithdrawal = cashWithdrawal;
    }

    void setBuyInAmount(String buyInAmount) {
        this.buyInAmount = buyInAmount;
    }

    void setAmountSold(String amountSold) {
        this.amountSold = amountSold;
    }

    void setManagementFee(String managementFee) {
        this.managementFee = managementFee;
    }

    void setHandlingFee(String handlingFee) {
        this.handlingFee = handlingFee;
    }

    void setRealTimeAmount(String realTimeAmount) {
        this.realTimeAmount = realTimeAmount;
    }

    void setCurrency(String currency) {
        this.currency = currency;
    }

    void setInitialEarnings(String initialEarnings) {
        this.initialEarnings = initialEarnings;
    }

    private void cleanData() {
        investmentPlatform = investmentPlatform.trim();
        investmentType = investmentType.trim();
        riskType = riskType.trim();
        investmentAmount = Computing.normalize(investmentAmount);
        cashWithdrawal = Computing.normalize(cashWithdrawal);
        buyInAmount = Computing.normalize(buyInAmount);
        amountSold = Computing.normalize(amountSold);
        managementFee = Computing.normalize(managementFee);
        handlingFee = Computing.normalize(handlingFee);
        realTimeAmount = Computing.normalize(realTimeAmount);
        currency = currency.trim();
        initialEarnings = Computing.normalize(initialEarnings);
    }

    boolean runCommand(int userID, Command command) {
        cleanData();
        return Model.Controller.AssetsData.InvestmentAsset.AddAsset.addInvestmentAsset(
                userID, command);
    }
}
