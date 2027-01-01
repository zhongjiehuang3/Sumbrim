package Model.TheFinancialSituationOfTheUser;

import Model.FixedTypes.RiskTypes;
import Model.Tools.Computing;
import Model.User;
import Model.UserAssets.InvestmentAsset;
import Model.UserAssets.NonInvestmentAsset;

/** Calculates low-risk liquid net assets and their proportions by currency. */
public class CurrencyDistributionOfVeryLowAndLowRiskInCurrentNetAssets {

    private String gbpLowRiskAmount = "0.00";
    private String cnyLowRiskAmount = "0.00";

    public String getTotalVeryLowAndLowRiskCurrentNetAssets_GBP() {
        return gbpLowRiskAmount;
    }

    public String getTotalVeryLowAndLowRiskCurrentNetAssets_CNY() {
        return cnyLowRiskAmount;
    }

    private double gbpLowRiskPercent = 0.0;
    private double cnyLowRiskPercent = 0.0;

    public double getPercentageOfVeryLowAndLowRiskCurrentNetAssetsHeldInGBP() {
        return gbpLowRiskPercent;
    }

    public double getPercentageOfVeryLowAndLowRiskCurrentNetAssetsHeldInCNY() {
        return cnyLowRiskPercent;
    }

    public void calculateTotalAmountOfVeryLowRiskCurrentNetAssetsHeldInVariousCurrencies(
            User user) {
        gbpLowRiskAmount = lowRiskAmount(user, "GBP");
        cnyLowRiskAmount = lowRiskAmount(user, "CNY");
    }

    private static String lowRiskAmount(User user, String currency) {
        long total = 0;
        if (user.getNonInvestmentAssets() != null) {
            for (NonInvestmentAsset asset : user.getNonInvestmentAssets()) {
                if (currency.equals(asset.getCurrency())
                        && RiskTypes.VERY_LOW_AND_LOW_RISK_TYPE
                                .name()
                                .equals(asset.getRiskType())) {
                    total = Math.addExact(total, Computing.toMinorUnits(asset.getAmount()));
                }
            }
        }
        if (user.getInvestmentAssets() != null) {
            for (InvestmentAsset asset : user.getInvestmentAssets()) {
                if (currency.equals(asset.getCurrency())) {
                    String cash =
                            RiskTypes.VERY_LOW_AND_LOW_RISK_TYPE.name().equals(asset.getRiskType())
                                    ? asset.getRealTimeAmount()
                                    : asset.getUninvestedAmount();
                    total = Math.addExact(total, Computing.toMinorUnits(cash));
                }
            }
        }
        return Computing.fromMinorUnits(
                Computing.convertMinorUnits(total, currency, user.getCurrencyCurrentChosen()));
    }

    public void calculatePercentageOfVeryLowAndLowRiskCurrentNetAssetsHeldInVariousCurrencies(
            RiskDistributionOfCurrentNetAssets riskDistributionOfCurrentNetAssets) {
        gbpLowRiskPercent =
                Computing.percentage(
                        gbpLowRiskAmount,
                        riskDistributionOfCurrentNetAssets
                                .getTotalVeryLowAndLowRiskCurrentNetAssets());
        cnyLowRiskPercent =
                Computing.percentage(
                        cnyLowRiskAmount,
                        riskDistributionOfCurrentNetAssets
                                .getTotalVeryLowAndLowRiskCurrentNetAssets());
    }
}
