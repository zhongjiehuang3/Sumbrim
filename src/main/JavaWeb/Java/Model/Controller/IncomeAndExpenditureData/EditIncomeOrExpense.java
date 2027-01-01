package Model.Controller.IncomeAndExpenditureData;

import Model.Tools.Computing;
import java.util.Set;

public class EditIncomeOrExpense {

    public static boolean editIncomeOrExpense(
            int userID,
            int id,
            String type,
            String platform,
            String name,
            String dateOfMonth,
            String monthOfYear,
            int year,
            String amount) {
        amount = Computing.normalize(amount);
        if (type == null
                || !Set.of("income", "expense", "transfer_in", "transfer_out")
                        .contains(type)) {
            throw new IllegalArgumentException("Invalid transaction type");
        }
        if (Computing.toMinorUnits(amount) < 0)
            throw new IllegalArgumentException("Transaction amount must be non-negative");
        return DatabaseService.Model.Controller.IncomeAndExpenditureData.EditIncomeOrExpense
                .editIncomeOrExpense(
                        userID, id, type, platform, name, dateOfMonth, monthOfYear, year, amount);
    }
}
