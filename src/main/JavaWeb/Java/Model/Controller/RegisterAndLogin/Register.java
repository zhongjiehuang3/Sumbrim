package Model.Controller.RegisterAndLogin;

public class Register {

    public static boolean userRegister(
            String emailAddress, String password, String surname, String forename) {
        if (!ConditionalityCheck.accountAlreadyExist(emailAddress)) {
            return DatabaseService.Model.Controller.RegisterAndLogin.Register.userRegister(
                    emailAddress, password, surname, forename);
        } else {
            return false;
        }
    }
}
