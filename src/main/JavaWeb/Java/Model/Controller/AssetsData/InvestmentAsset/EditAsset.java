package Model.Controller.AssetsData.InvestmentAsset;

import Model.Tools.Computing;

public class EditAsset {

    public static boolean editInvestmentAsset(
            int userID,
            int id,
            String investmentPlatform,
            String investmentType,
            String riskType,
            String investmentAmount,
            String cashWithdrawal,
            String buyInAmount,
            String amountSold,
            String managementFee,
            String handlingFee,
            String realTimeAmount,
            String initialEarnings,
            String currency) {
        investmentAmount = Computing.normalize(investmentAmount);
        cashWithdrawal = Computing.normalize(cashWithdrawal);
        buyInAmount = Computing.normalize(buyInAmount);
        amountSold = Computing.normalize(amountSold);
        managementFee = Computing.normalize(managementFee);
        handlingFee = Computing.normalize(handlingFee);
        realTimeAmount = Computing.normalize(realTimeAmount);
        initialEarnings = Computing.normalize(initialEarnings);
        return DatabaseService.Model.Controller.AssetsData.InvestmentAsset.EditAsset
                .editInvestmentAsset(
                        userID,
                        id,
                        investmentPlatform,
                        investmentType,
                        riskType,
                        investmentAmount,
                        cashWithdrawal,
                        buyInAmount,
                        amountSold,
                        managementFee,
                        handlingFee,
                        realTimeAmount,
                        initialEarnings,
                        currency);
    }
}
