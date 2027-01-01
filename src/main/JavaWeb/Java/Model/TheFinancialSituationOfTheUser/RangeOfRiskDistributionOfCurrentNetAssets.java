package Model.TheFinancialSituationOfTheUser;

import Model.Tools.Computing;

/** Calculates the target risk distribution of current net assets in a selected currency. */
public class RangeOfRiskDistributionOfCurrentNetAssets {

    // The public getters retain the original property names for report consumers.
    private String lowMinAmount = "0.00";
    private String lowMaxAmount = "0.00";
    private String mediumMinAmount = "0.00";
    private String mediumMaxAmount = "0.00";
    private String highMinAmount = "0.00";
    private String highMaxAmount = "0.00";

    public String
            getTotalAmountOfVeryLowAndLowRiskCurrentNetAssets_distributionRegulations_minimum() {
        return lowMinAmount;
    }

    public String
            getTotalAmountOfVeryLowAndLowRiskCurrentNetAssets_distributionRegulations_maximum() {
        return lowMaxAmount;
    }

    public String
            getTotalAmountOfMediumLowAndMediumRiskCurrentNetAssets_distributionRegulations_minimum() {
        return mediumMinAmount;
    }

    public String
            getTotalAmountOfMediumLowAndMediumRiskCurrentNetAssets_distributionRegulations_maximum() {
        return mediumMaxAmount;
    }

    public String
            getTotalAmountOfMediumHighAndHighRiskCurrentNetAssets_distributionRegulations_minimum() {
        return highMinAmount;
    }

    public String
            getTotalAmountOfMediumHighAndHighRiskCurrentNetAssets_distributionRegulations_maximum() {
        return highMaxAmount;
    }

    private double lowMinPercent = 0.0;
    private double lowMaxPercent = 0.0;
    private double mediumMinPercent = 0.0;
    private double mediumMaxPercent = 0.0;
    private double highMinPercent = 0.0;
    private double highMaxPercent = 0.0;

    public double
            getPercentageOfTotalAmountOfVeryLowAndLowRiskCurrentNetAssetsHeld_distributionRegulations_minimum() {
        return lowMinPercent;
    }

    public double
            getPercentageOfTotalAmountOfVeryLowAndLowRiskCurrentNetAssetsHeld_distributionRegulations_maximum() {
        return lowMaxPercent;
    }

    public double
            getPercentageOfTotalAmountOfMediumLowAndMediumRiskCurrentNetAssetsHeld_distributionRegulations_minimum() {
        return mediumMinPercent;
    }

    public double
            getPercentageOfTotalAmountOfMediumLowAndMediumRiskCurrentNetAssetsHeld_distributionRegulations_maximum() {
        return mediumMaxPercent;
    }

    public double
            getPercentageOfTotalAmountOfMediumHighAndHighRiskCurrentNetAssetsHeld_distributionRegulations_minimum() {
        return highMinPercent;
    }

    public double
            getPercentageOfTotalAmountOfMediumHighAndHighRiskCurrentNetAssetsHeld_distributionRegulations_maximum() {
        return highMaxPercent;
    }

    public void calculateRequiredDistributionOfLiquidAssetsAndAnnualisedRatesOfReturn(
            TotalCurrentNetAssets totalCurrentNetAssets, double rate) {
        if (!Double.isFinite(rate)) throw new IllegalArgumentException("Expected a finite rate");
        long totalMinor = Computing.toMinorUnits(totalCurrentNetAssets.getTotalCurrentNetAssets());

        // Each band includes its upper rate threshold. An older implementation
        // overwrote the calculated upper bounds with zero-valued local variables.
        int lowFloorPercent;
        if (rate <= 0) lowFloorPercent = 100;
        else if (rate <= 10) lowFloorPercent = 100 - (int) Math.ceil(rate) * 5;
        else if (rate <= 12) lowFloorPercent = 45;
        else if (rate <= 14) lowFloorPercent = 35;
        else if (rate <= 16) lowFloorPercent = 25;
        else if (rate <= 18) lowFloorPercent = 15;
        else lowFloorPercent = 10;
        int mediumLimitPercent = 100 - lowFloorPercent;
        int highLimitPercent = Math.min(mediumLimitPercent, 30);

        // Scale each bound independently in minor units, rounding ties away from zero.
        lowMinAmount =
                Computing.fromMinorUnits(Computing.scale(totalMinor, lowFloorPercent, 100));
        lowMaxAmount = Computing.fromMinorUnits(totalMinor);
        mediumMinAmount = "0.00";
        mediumMaxAmount =
                Computing.fromMinorUnits(Computing.scale(totalMinor, mediumLimitPercent, 100));
        highMinAmount = "0.00";
        highMaxAmount =
                Computing.fromMinorUnits(Computing.scale(totalMinor, highLimitPercent, 100));

        // A zero net total sets all percentages to zero, even for offsetting balances.
        lowMinPercent = totalMinor == 0 ? 0 : lowFloorPercent;
        lowMaxPercent = totalMinor == 0 ? 0 : 100;
        mediumMinPercent = 0;
        mediumMaxPercent = totalMinor == 0 ? 0 : mediumLimitPercent;
        highMinPercent = 0;
        highMaxPercent = totalMinor == 0 ? 0 : highLimitPercent;
    }
}
