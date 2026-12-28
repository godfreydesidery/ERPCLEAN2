package com.erp.modules.notifications.service.channel;

/** A message was not accepted. {@link #getMessage()} is safe to show to an administrator. */
public class SendFailure extends Exception {

    private final boolean certainlyNotSent;

    private SendFailure(String message, boolean certainlyNotSent, Throwable cause) {
        super(message, cause);
        this.certainlyNotSent = certainlyNotSent;
    }

    /** The provider clearly refused it, so another account may be tried. */
    public static SendFailure refused(String message, Throwable cause) {
        return new SendFailure(message, true, cause);
    }

    /** No clear answer: it may have been sent, so it must not be sent again through another account. */
    public static SendFailure uncertain(String message, Throwable cause) {
        return new SendFailure(message, false, cause);
    }

    public boolean certainlyNotSent() {
        return certainlyNotSent;
    }
}
