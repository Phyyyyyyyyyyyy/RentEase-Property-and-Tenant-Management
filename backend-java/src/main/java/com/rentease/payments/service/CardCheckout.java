package com.rentease.payments.service;

/** A hosted card payment page (Stripe). Tests use their own instead. */
public interface CardCheckout {
    /**
     * A checkout as the provider knows it.
     *
     * @param url       the page to send the tenant to (null once it is closed)
     * @param amount    centavos
     * @param reference what create() was given
     */
    record Session(String id, String url, boolean paid, boolean expired, long amount, String currency, String reference) {}

    /** Starts a checkout for `amount` centavos. The provider sends the tenant to one of the two addresses afterwards. */
    Session create(long amount, String reference, String successUrl, String cancelUrl);

    /** The checkout's current state, or null if the provider doesn't know it. */
    Session find(String id);
}
