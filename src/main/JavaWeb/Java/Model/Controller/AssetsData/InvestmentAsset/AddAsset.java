package Model.Controller.AssetsData.InvestmentAsset;

import Controller.AssetsData.InvestmentAsset.AddAsset.Command;
import Model.Controller.AssetsData.CommonFunctions;
import Model.Tools.Computing;

public class AddAsset {

    public static boolean addInvestmentAsset(int userID, Command command) {
        Computing.normalize(command.getInvestmentAmount());
        Computing.normalize(command.getCashWithdrawal());
        Computing.normalize(command.getBuyInAmount());
        Computing.normalize(command.getAmountSold());
        Computing.normalize(command.getManagementFee());
        Computing.normalize(command.getHandlingFee());
        Computing.normalize(command.getRealTimeAmount());
        Computing.normalize(command.getInitialEarnings());
        if (!CommonFunctions.assetAlreadyExist(userID, command.getInvestmentPlatform())) {
            return DatabaseService.Model.Controller.AssetsData.InvestmentAsset.AddAsset
                    .addInvestmentAsset(userID, command);
        } else {
            return false;
        }
    }
}
