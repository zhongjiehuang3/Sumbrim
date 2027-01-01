package Model.TheFinancialSituationOfTheUser;

import Model.FixedTypes.Currencies;
import Model.Tools.Computing;
import Model.User;
import Model.UserAssets.InvestmentAsset;
import Model.UserAssets.NonInvestmentAsset;

/** Calculates balances and proportions for the three asset risk groups. */
public class RiskDistributionOfCurrentNetAssets {

    private String lowRiskAmount = "0.00";
    private String mediumRiskAmount = "0.00";
    private String highRiskAmount = "0.00";

    public String getTotalVeryLowAndLowRiskCurrentNetAssets() {
        return lowRiskAmount;
    }

    public String getTotalMediumLowAndMediumRiskCurrentNetAssets() {
        return mediumRiskAmount;
    }

    public String getTotalMediumHighAndHighRiskCurrentNetAssets() {
        return highRiskAmount;
    }

    private double lowRiskPercent = 0.0;
    private double mediumRiskPercent = 0.0;
    private double highRiskPercent = 0.0;

    public double getPercentageOfTotalVeryLowAndLowRiskCurrentNetAssets() {
        return lowRiskPercent;
    }

    public double getPercentageOfTotalMediumLowAndMediumRiskCurrentNetAssets() {
        return mediumRiskPercent;
    }

    public double getPercentageOfTotalMediumHighAndHighRiskCurrentNetAssets() {
        return highRiskPercent;
    }

    public void calculateTheRiskDistributionOfTotalCurrentNetAssets(User user) {
        long[] riskTotals = new long[3];
        for (Currencies currency : Currencies.values()) {
            long[] nativeRiskTotals = new long[3];
            if (user.getNonInvestmentAssets() != null) {
                for (NonInvestmentAsset asset : user.getNonInvestmentAssets()) {
                    if (currency.name().equals(asset.getCurrency())) {
                        int risk = riskIndex(asset.getRiskType());
                        nativeRiskTotals[risk] =
                                Math.addExact(
                                        nativeRiskTotals[risk],
                                        Computing.toMinorUnits(asset.getAmount()));
                    }
                }
            }

            if (user.getInvestmentAssets() != null) {
                for (InvestmentAsset asset : user.getInvestmentAssets()) {
                    if (currency.name().equals(asset.getCurrency())) {
                        int risk = riskIndex(asset.getRiskType());
                        long currentMinor = Computing.toMinorUnits(asset.getRealTimeAmount());
                        // Cash is already part of the account value. Only the remainder
                        // belongs to the investment risk band.
                        long cashMinor =
                                risk == 0
                                        ? currentMinor
                                        : Computing.toMinorUnits(asset.getUninvestedAmount());
                        nativeRiskTotals[0] = Math.addExact(nativeRiskTotals[0], cashMinor);
                        if (risk != 0) {
                            nativeRiskTotals[risk] =
                                    Math.addExact(
                                            nativeRiskTotals[risk],
                                            Math.subtractExact(currentMinor, cashMinor));
                        }
                    }
                }
            }

            // Convert each native currency subtotal once per risk band.
            for (int risk = 0; risk < 3; risk++) {
                riskTotals[risk] =
                        Math.addExact(
                                riskTotals[risk],
                                Computing.convertMinorUnits(
                                        nativeRiskTotals[risk],
                                        currency.name(),
                                        user.getCurrencyCurrentChosen()));
            }
        }
        lowRiskAmount = Computing.fromMinorUnits(riskTotals[0]);
        mediumRiskAmount = Computing.fromMinorUnits(riskTotals[1]);
        highRiskAmount = Computing.fromMinorUnits(riskTotals[2]);
    }

    private static int riskIndex(String riskType) {
        return switch (riskType) {
            case "VERY_LOW_AND_LOW_RISK_TYPE" -> 0;
            case "MEDIUM_LOW_AND_MEDIUM_RISK_TYPE" -> 1;
            case "MEDIUM_HIGH_AND_HIGH_RISK_TYPE" -> 2;
            default -> throw new IllegalArgumentException("Unknown risk type");
        };
    }

    public void calculatePercentageOfTotalVeryLowAndLowRiskCurrentNetAssets(
            TotalCurrentNetAssets totalCurrentNetAssets) {
        lowRiskPercent =
                Computing.percentage(lowRiskAmount, totalCurrentNetAssets.getTotalCurrentNetAssets());
    }

    public void calculatePercentageOfTotalMediumLowAndMediumRiskCurrentNetAssets(
            TotalCurrentNetAssets totalCurrentNetAssets) {
        mediumRiskPercent =
                Computing.percentage(mediumRiskAmount, totalCurrentNetAssets.getTotalCurrentNetAssets());
    }

    public void calculatePercentageOfTotalMediumHighAndHighRiskCurrentNetAssets(
            TotalCurrentNetAssets totalCurrentNetAssets) {
        highRiskPercent =
                Computing.percentage(highRiskAmount, totalCurrentNetAssets.getTotalCurrentNetAssets());
    }
}
