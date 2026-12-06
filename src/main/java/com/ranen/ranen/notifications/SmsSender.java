package com.ranen.ranen.notifications;

public interface SmsSender {
    /** Sends the message and returns the provider's reference (maybe null). */
    SendReceipt send(String phone, String message);
}
