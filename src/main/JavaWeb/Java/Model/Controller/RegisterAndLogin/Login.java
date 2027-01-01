package Model.Controller.RegisterAndLogin;

import Model.User;

public class Login {

    public static boolean userLogin(User user, String username, String password) {
        return DatabaseService.Model.Controller.RegisterAndLogin.Login.userLogin(
                user, username, password);
    }
}
