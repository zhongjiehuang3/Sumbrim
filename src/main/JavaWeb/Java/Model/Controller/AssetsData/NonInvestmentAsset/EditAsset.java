package Model.Controller.AssetsData.NonInvestmentAsset;

import Model.Tools.Computing;

public class EditAsset {

    public static boolean editNonInvestmentAsset(
            int userID,
            int id,
            String assetName,
            String assetType,
            String riskType,
            String amount,
            String currency) {
        amount = Computing.normalize(amount);
        return DatabaseService.Model.Controller.AssetsData.NonInvestmentAsset.EditAsset
                .editNonInvestmentAsset(
                        userID, id, assetName, assetType, riskType, amount, currency);
    }
}
