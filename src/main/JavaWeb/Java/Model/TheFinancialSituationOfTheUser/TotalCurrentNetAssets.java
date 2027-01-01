package Model.TheFinancialSituationOfTheUser;

import Model.FixedTypes.Currencies;
import Model.Tools.Computing;
import Model.User;
import Model.UserAssets.Asset;

/** Stores and calculates the user's net asset value in the selected currency. */
public class TotalCurrentNetAssets {
    private String totalCurrentNetAssets = "0.00";

    public String getTotalCurrentNetAssets() {
        return totalCurrentNetAssets;
    }

    public void calculateTotalCurrentNetAssets(User user) {
        long totalMinor = 0;
        for (Currencies currency : Currencies.values()) {
            long nativeMinor =
                    Math.addExact(
                            calculateTotalAmountForCurrency(
                                    user.getNonInvestmentAssets(), currency.name()),
                            calculateTotalAmountForCurrency(
                                    user.getInvestmentAssets(), currency.name()));
            totalMinor =
                    Math.addExact(
                            totalMinor,
                            Computing.convertMinorUnits(
                                    nativeMinor, currency.name(), user.getCurrencyCurrentChosen()));
        }
        totalCurrentNetAssets = Computing.fromMinorUnits(totalMinor);
    }

    static long calculateTotalAmountForCurrency(Asset[] assets, String currency) {
        long totalMinor = 0;
        if (assets != null) {
            for (Asset asset : assets) {
                if (currency.equals(asset.getCurrency())) {
                    totalMinor =
                            Math.addExact(totalMinor, Computing.toMinorUnits(asset.getAmount()));
                }
            }
        }
        return totalMinor;
    }
}
