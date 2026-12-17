package com.actify.invoice.entity;

/** Closing a batch stops new uploads. Its accepted files can still finish extraction and review. */
public enum BatchStatus {
    OPEN,
    CLOSED
}
