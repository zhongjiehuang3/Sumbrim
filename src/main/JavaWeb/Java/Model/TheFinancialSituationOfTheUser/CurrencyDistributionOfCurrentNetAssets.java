package Model.TheFinancialSituationOfTheUser;

import Model.Tools.Computing;
import Model.User;

/** Calculates current net assets and their proportions by currency. */
public class CurrencyDistributionOfCurrentNetAssets {

    private String gbpAmount = "0.00";
    private String cnyAmount = "0.00";

    public String getAmountOfCurrentNetAssetsHeldInGBP() {
        return gbpAmount;
    }

    public String getAmountOfCurrentNetAssetsHeldInCNY() {
        return cnyAmount;
    }

    private double gbpPercent = 0.0;
    private double cnyPercent = 0.0;

    public double getPercentageOfAmountOfCurrentNetAssetsHeldInGBP() {
        return gbpPercent;
    }

    public double getPercentageOfAmountOfCurrentNetAssetsHeldInCNY() {
        return cnyPercent;
    }

    public void calculateTheAmountOfCurrentNetAssetsHeldInVariousCurrencies(User user) {
        long gbpMinor =
                Math.addExact(
                        TotalCurrentNetAssets.calculateTotalAmountForCurrency(
                                user.getNonInvestmentAssets(), "GBP"),
                        TotalCurrentNetAssets.calculateTotalAmountForCurrency(
                                user.getInvestmentAssets(), "GBP"));
        long cnyMinor =
                Math.addExact(
                        TotalCurrentNetAssets.calculateTotalAmountForCurrency(
                                user.getNonInvestmentAssets(), "CNY"),
                        TotalCurrentNetAssets.calculateTotalAmountForCurrency(
                                user.getInvestmentAssets(), "CNY"));
        gbpAmount =
                Computing.fromMinorUnits(
                        Computing.convertMinorUnits(
                                gbpMinor, "GBP", user.getCurrencyCurrentChosen()));
        cnyAmount =
                Computing.fromMinorUnits(
                        Computing.convertMinorUnits(
                                cnyMinor, "CNY", user.getCurrencyCurrentChosen()));
    }

    public void calculateThePercentageOfTheAmountOfCurrentNetAssetsHeldInVariousCurrencies(
            TotalCurrentNetAssets totalCurrentNetAssets) {
        gbpPercent =
                Computing.percentage(gbpAmount, totalCurrentNetAssets.getTotalCurrentNetAssets());
        cnyPercent =
                Computing.percentage(cnyAmount, totalCurrentNetAssets.getTotalCurrentNetAssets());
    }
}
