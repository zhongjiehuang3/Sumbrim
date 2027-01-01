package Model.Controller.InflationRatesData;

public class EditInflationRate {

    public static boolean editInflationRate(
            int id, double annualInflationRate, String currency, String date) {
        return DatabaseService.Model.Controller.InflationRatesData.EditInflationRate
                .editInflationRate(id, annualInflationRate, currency, date);
    }
}
