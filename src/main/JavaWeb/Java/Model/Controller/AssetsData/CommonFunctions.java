package Model.Controller.AssetsData;

public class CommonFunctions {

    public static boolean assetAlreadyExist(int userID, String assetName) {
        return DatabaseService.Model.Controller.AssetsData.CommonFunctions.assetAlreadyExist(
                userID, assetName);
    }
}
