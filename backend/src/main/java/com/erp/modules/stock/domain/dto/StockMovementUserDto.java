package com.erp.modules.stock.domain.dto;

/**
 * A user who posted movements in the Stock Movement report's period (B-26) — the options of its
 * "Posted by" filter, taken from the report itself so the picker needs no user-administration
 * permission.
 *
 * @param uid  the user's uid (the {@code userUid} filter value)
 * @param name the user's display name
 */
public record StockMovementUserDto(String uid, String name) {
}
