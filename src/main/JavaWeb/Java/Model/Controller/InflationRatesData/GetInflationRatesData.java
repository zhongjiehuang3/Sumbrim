package Model.Controller.InflationRatesData;

public class GetInflationRatesData {

    public static class InflationRate {

        private int ID;
        private double annualInflationRate;
        private String currency, date;

        public int getID() {
            return ID;
        }

        public double getAnnualInflationRate() {
            return annualInflationRate;
        }

        public String getCurrency() {
            return currency;
        }

        public String getDate() {
            return date;
        }

        public void setID(int ID) {
            this.ID = ID;
        }

        public void setAnnualInflationRate(double annualInflationRate) {
            this.annualInflationRate = annualInflationRate;
        }

        public void setCurrency(String currency) {
            this.currency = currency;
        }

        public void setDate(String date) {
            this.date = date;
        }
    }
}
