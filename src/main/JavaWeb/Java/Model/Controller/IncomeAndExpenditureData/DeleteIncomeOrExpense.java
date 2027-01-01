package Model.Controller.IncomeAndExpenditureData;

public class DeleteIncomeOrExpense {

    public static boolean deleteIncomeOrExpense(
            int userID,
            int id,
            String type,
            String platform,
            String amount) {
        return DatabaseService.Model.Controller.IncomeAndExpenditureData.DeleteIncomeOrExpense
                .deleteIncomeOrExpense(userID, id, type, platform, amount);
    }
}
