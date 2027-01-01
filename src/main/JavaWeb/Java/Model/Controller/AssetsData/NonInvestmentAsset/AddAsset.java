package Model.Controller.AssetsData.NonInvestmentAsset;

import Controller.AssetsData.NonInvestmentAsset.AddAsset.Command;
import Model.Controller.AssetsData.CommonFunctions;
import Model.Tools.Computing;

public class AddAsset {

    public static boolean addNonInvestmentAsset(int userID, Command command) {
        Computing.normalize(command.getAmount());
        if (!CommonFunctions.assetAlreadyExist(userID, command.getAssetName())) {
            return DatabaseService.Model.Controller.AssetsData.NonInvestmentAsset.AddAsset
                    .addNonInvestmentAsset(userID, command);
        } else {
            return false;
        }
    }
}
