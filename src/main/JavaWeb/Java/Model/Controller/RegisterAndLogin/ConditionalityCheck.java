package Model.Controller.RegisterAndLogin;

public class ConditionalityCheck {

    public static boolean isEmailAddressValid(String emailAddress) {
        int length = emailAddress.length();
        boolean hasSingleAtSign = containsOneAtSign(emailAddress, length);
        boolean domainAllowed = false;
        if (hasSingleAtSign) {
            int domainStart = findDomainStart(emailAddress);
            domainAllowed = isAllowedDomain(emailAddress, domainStart);
        }
        return hasSingleAtSign && domainAllowed;
    }

    private static boolean containsOneAtSign(String emailAddress, int length) {
        boolean foundAtSign = false;
        int atSignCount = 0;
        for (int i = 0; i < length; i++) {
            if (emailAddress.charAt(i) == '@') {
                foundAtSign = true;
                atSignCount++;
            }
        }
        return foundAtSign && atSignCount == 1;
    }

    private static int findDomainStart(String emailAddress) {
        int index = -1;
        boolean searching = true;
        while (searching) {
            index++;
            if (emailAddress.charAt(index) == '@') {
                searching = false;
            }
        }
        return index + 1;
    }

    private static boolean isAllowedDomain(String emailAddress, int domainStart) {
        String domain = emailAddress.substring(domainStart);
        return domain.equals("outlook.com")
                || domain.equals("gmail.com")
                || domain.equals("qq.com")
                || domain.equals("icloud.com");
    }

    static boolean accountAlreadyExist(String emailAddress) {
        return DatabaseService.Model.Controller.RegisterAndLogin.ConditionalityCheck
                .accountAlreadyExist(emailAddress);
    }
}
