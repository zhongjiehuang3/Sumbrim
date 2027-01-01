package Model.TheFinancialSituationOfTheUser;

import Model.Tools.Computing;
import Model.Tools.DateFormat;
import Model.User;
import Model.UserAssets.BalanceOfIncomeAndExpenditure;
import Model.UserAssets.InvestmentAsset;
import Model.UserAssets.NonInvestmentAsset;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Date;
import java.util.Objects;

public class BasicVariablesAndData {

    private String idealEarnings = "0.00";

    public String getIdealEarnings() {
        return idealEarnings;
    }

    private double degreeOfCompletion = 0.0;

    public double getDegreeOfCompletion() {
        return degreeOfCompletion;
    }

    private String[] earningsPlatforms = null;
    private String[] actualEarnings = {"0.00", "0.00"};

    public String[] getActualEarnings_platforms() {
        return earningsPlatforms;
    }

    public String[] getActualEarnings() {
        return actualEarnings;
    }

    private String cycleEarnings = "0.00";

    public String getCycleEarnings() {
        return cycleEarnings;
    }

    private String otherPassiveIncome = "0.00";
    private String priorEarnings = "0.00";
    private String accumulatedAmount = "0.00";

    public String getActualEarningsBeforeInBasicVariablesAndData() {
        return priorEarnings;
    }

    public String getAccumulatedAmountInBasicVariablesAndData() {
        return accumulatedAmount;
    }

    public void setOtherAccumulatedPassiveIncomeInBasicVariablesAndData(String otherPassiveIncome) {
        this.otherPassiveIncome = Computing.normalizeStored(otherPassiveIncome);
    }

    public void setActualEarningsBeforeInBasicVariablesAndData(String priorEarnings) {
        this.priorEarnings = Computing.normalizeStored(priorEarnings);
    }

    public void setAccumulatedAmountInBasicVariablesAndData(String accumulatedAmount) {
        this.accumulatedAmount = Computing.normalizeStored(accumulatedAmount);
    }

    private double[] gbpInflationRates = null;
    private double[] cnyInflationRates = null;
    private String currentDate = null;

    public double[] getSelectedInflationRates_GBP() {
        return gbpInflationRates;
    }

    public double[] getSelectedInflationRates_CNY() {
        return cnyInflationRates;
    }

    public void setSelectedInflationRates_GBP(double[] gbpInflationRates) {
        this.gbpInflationRates =
                gbpInflationRates == null || gbpInflationRates.length == 0
                        ? null
                        : gbpInflationRates;
    }

    public void setSelectedInflationRates_CNY(double[] cnyInflationRates) {
        this.cnyInflationRates =
                cnyInflationRates == null || cnyInflationRates.length == 0
                        ? null
                        : cnyInflationRates;
    }

    public void setCurrentDate(String currentDate) {
        this.currentDate = currentDate;
    }

    private String[] gbpInflationDates = null;
    private String[] cnyInflationDates = null;

    public String[] getSelectedInflationRateDates_GBP() {
        return gbpInflationDates;
    }

    public String[] getSelectedInflationRateDates_CNY() {
        return cnyInflationDates;
    }

    public void setSelectedDates_GBP(String[] gbpInflationDates) {
        this.gbpInflationDates =
                gbpInflationDates == null || gbpInflationDates.length == 0
                        ? null
                        : gbpInflationDates;
    }

    public void setSelectedDates_CNY(String[] cnyInflationDates) {
        this.cnyInflationDates =
                cnyInflationDates == null || cnyInflationDates.length == 0
                        ? null
                        : cnyInflationDates;
    }

    private double gbpPriorInflationRate = 0.0;
    private double cnyPriorInflationRate = 0.0;

    public void setSelectedInflationRateBeforeSelection_GBP(double gbpPriorInflationRate) {
        this.gbpPriorInflationRate = gbpPriorInflationRate;
    }

    public void setSelectedInflationRateBeforeSelection_CNY(double cnyPriorInflationRate) {
        this.cnyPriorInflationRate = cnyPriorInflationRate;
    }

    public void calculateIdealEarnings(User user) {
        BalanceOfIncomeAndExpenditure[] entries = user.getBalanceOfIncomesAndExpenditures();
        if (entries == null) entries = new BalanceOfIncomeAndExpenditure[0];
        NonInvestmentAsset[] nonInvestmentAssets = user.getNonInvestmentAssets();
        if (nonInvestmentAssets == null) nonInvestmentAssets = new NonInvestmentAsset[0];
        InvestmentAsset[] investmentAssets = user.getInvestmentAssets();
        if (investmentAssets == null) investmentAssets = new InvestmentAsset[0];

        long earningsMinor = 0;
        long assetMinor, entryMinor;
        int assetCount, entryCount;

        assetCount = nonInvestmentAssets.length;
        for (int i = 0; i < assetCount; i++) {
            assetMinor =
                    currencyConversion(
                            user.getCurrencyCurrentChosen(),
                            Computing.toMinorUnits(nonInvestmentAssets[i].getAmount()),
                            nonInvestmentAssets[i].getCurrency());
            earningsMinor =
                    addAssetInflation(
                            earningsMinor,
                            assetMinor,
                            nonInvestmentAssets[i].getCurrency(),
                            nonInvestmentAssets[i].getDate());
        }

        assetCount = investmentAssets.length;
        for (int i = 0; i < assetCount; i++) {
            assetMinor =
                    currencyConversion(
                            user.getCurrencyCurrentChosen(),
                            Computing.toMinorUnits(investmentAssets[i].getRealTimeAmount()),
                            investmentAssets[i].getCurrency());
            earningsMinor =
                    addAssetInflation(
                            earningsMinor,
                            assetMinor,
                            investmentAssets[i].getCurrency(),
                            investmentAssets[i].getDate());
        }

        entryCount = entries.length;
        for (int i = 0; i < entryCount; i++) {
            if (!"income".equals(entries[i].getType())
                    && !"expense".equals(entries[i].getType())) {
                continue;
            }
            entryMinor =
                    currencyConversion(
                            user.getCurrencyCurrentChosen(),
                            Computing.toMinorUnits(entries[i].getAmount()),
                            entries[i].getCurrency());
            // Reverse the effect of each external flow up to its posting date.
            if (Objects.equals(entries[i].getType(), "income")) {
                entryMinor = Math.negateExact(entryMinor);
            }
            earningsMinor = addTransactionInflation(user, entries[i], earningsMinor, entryMinor);
        }
        idealEarnings = Computing.fromMinorUnits(earningsMinor);
    }

    private long addAssetInflation(
            long earningsMinor, long assetMinor, String assetCurrency, Date assetDate) {
        return addInflationAdjustment(
                earningsMinor,
                assetMinor,
                assetCurrency,
                DateFormat.setToString(assetDate),
                currentDate);
    }

    private long addTransactionInflation(
            User user, BalanceOfIncomeAndExpenditure entry, long earningsMinor, long amount) {
        Date opened = null;
        if (user.getNonInvestmentAssets() != null) {
            for (NonInvestmentAsset asset : user.getNonInvestmentAssets()) {
                if (Objects.equals(asset.getAssetName(), entry.getPlatform())) {
                    opened = asset.getDate();
                    break;
                }
            }
        }
        if (user.getInvestmentAssets() != null) {
            for (InvestmentAsset asset : user.getInvestmentAssets()) {
                if (Objects.equals(asset.getInvestmentPlatform(), entry.getPlatform())) {
                    opened = asset.getDate();
                    break;
                }
            }
        }
        return addInflationAdjustment(
                earningsMinor,
                amount,
                entry.getCurrency(),
                DateFormat.setToString(opened),
                DateFormat.setToString(entry.getDate()));
    }

    private long addInflationAdjustment(
            long total, long amount, String currency, String from, String to) {
        if (from == null || to == null || from.compareTo(to) >= 0) return total;
        String[] dates;
        double[] rates;
        double activeRate;
        switch (currency) {
            case "GBP" -> {
                dates = gbpInflationDates;
                rates = gbpInflationRates;
                activeRate = gbpPriorInflationRate;
            }
            case "CNY" -> {
                dates = cnyInflationDates;
                rates = cnyInflationRates;
                activeRate = cnyPriorInflationRate;
            }
            default -> throw new IllegalArgumentException("Unknown currency");
        }
        String cursor = from;
        if (dates != null) {
            if (rates == null || dates.length != rates.length)
                throw new IllegalStateException("Inflation dates and rates differ");
            for (int i = 0; i < dates.length; i++) {
                if (i > 0 && dates[i].compareTo(dates[i - 1]) < 0)
                    throw new IllegalStateException("Inflation dates must be ordered");
                if (dates[i].compareTo(from) <= 0) {
                    activeRate = rates[i];
                    continue;
                }
                if (dates[i].compareTo(to) >= 0) break;
                total = calculateAmount(total, cursor, dates[i], amount, activeRate);
                cursor = dates[i];
                activeRate = rates[i];
            }
        }
        return calculateAmount(total, cursor, to, amount, activeRate);
    }

    private static long currencyConversion(String chosen, long minor, String currency) {
        return Computing.convertMinorUnits(minor, currency, chosen);
    }

    private static long calculateAmount(
            long earningsMinor,
            String dateBefore,
            String dateAfter,
            long amount,
            double selectedInflationRate) {
        if (dateBefore == null || dateAfter == null || amount == 0) return earningsMinor;
        LocalDate before = LocalDate.parse(dateBefore);
        LocalDate after = LocalDate.parse(dateAfter);
        long days = ChronoUnit.DAYS.between(before, after);
        if (days <= 0) return earningsMinor;
        // The stored DECIMAL(5,2) percentage becomes an integer count of basis points.
        long basisPoints = Computing.toMinorUnits(Double.toString(selectedInflationRate));
        // Prorate over 365.25 days (1461 / 4). Divide by 10,000 for basis points
        // and round each interval to a minor unit, with ties away from zero.
        long numerator = Math.multiplyExact(Math.multiplyExact(days, basisPoints), 4);
        return Math.addExact(earningsMinor, Computing.scale(amount, numerator, 14_610_000));
    }

    public void calculateDegreeOfCompletion() {
        degreeOfCompletion =
                Computing.percentage(actualEarnings[actualEarnings.length - 1], idealEarnings);
    }

    public void calculateActualEarnings(User user) {
        InvestmentAsset[] assets = user.getInvestmentAssets();
        if (assets == null) assets = new InvestmentAsset[0];
        earningsPlatforms = new String[assets.length];
        actualEarnings = new String[assets.length + 2];
        long total = Computing.toMinorUnits(otherPassiveIncome);
        for (int i = 0; i < assets.length; i++) {
            earningsPlatforms[i] = assets[i].getInvestmentPlatform();
            actualEarnings[i] =
                    Computing.convert(
                            assets[i].getEarnings(),
                            assets[i].getCurrency(),
                            user.getCurrencyCurrentChosen());
            total = Math.addExact(total, Computing.toMinorUnits(actualEarnings[i]));
        }
        actualEarnings[assets.length] = otherPassiveIncome;
        actualEarnings[assets.length + 1] = Computing.fromMinorUnits(total);
    }

    public void calculateCycleEarnings() {
        cycleEarnings = Computing.subtract(actualEarnings[actualEarnings.length - 1], priorEarnings);
    }
}
