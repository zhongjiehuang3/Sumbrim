package Model.UserAssets;

/** Base asset contract: every asset has a currency and an amount. */
public interface Asset {

    String getCurrency();

    String getAmount();
}
