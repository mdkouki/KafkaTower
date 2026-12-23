package com.lynra.kafkatower.ownership.domain;

public enum RequestType {
    /** The initiating team asks to become the owner; the counterparty is the current owner, if any. */
    TAKE,
    /** The owner asks to give the topic to the counterparty team. */
    HANDOVER
}
