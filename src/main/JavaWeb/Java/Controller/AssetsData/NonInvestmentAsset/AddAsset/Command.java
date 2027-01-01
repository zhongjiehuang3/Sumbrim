package Controller.AssetsData.NonInvestmentAsset.AddAsset;

import Model.Tools.Computing;

public class Command {

    private String assetName = null;
    private String assetType = null;
    private String riskType = null;
    private String amount = null;
    private String currency = null;

    public String getAssetName() {
        return assetName;
    }

    public String getAssetType() {
        return assetType;
    }

    public String getRiskType() {
        return riskType;
    }

    public String getAmount() {
        return amount;
    }

    public String getCurrency() {
        return currency;
    }

    void setAssetName(String assetName) {
        this.assetName = assetName;
    }

    void setAssetType(String assetType) {
        this.assetType = assetType;
    }

    void setRiskType(String riskType) {
        this.riskType = riskType;
    }

    void setAmount(String amount) {
        this.amount = amount;
    }

    void setCurrency(String currency) {
        this.currency = currency;
    }

    private void cleanData() {
        assetName = assetName.trim();
        assetType = assetType.trim();
        riskType = riskType.trim();
        amount = Computing.normalize(amount);
        currency = currency.trim();
    }

    boolean runCommand(int userID, Command command) {
        cleanData();
        return Model.Controller.AssetsData.NonInvestmentAsset.AddAsset.addNonInvestmentAsset(
                userID, command);
    }
}
