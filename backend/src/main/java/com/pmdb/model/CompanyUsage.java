package com.pmdb.model;

import com.pmdb.model.entity.CompanyLabel;

/**
 * A studio or network with the number of distinct live entries the session can see that carry it (never zero: an unused
 * one is not listed).
 */
public record CompanyUsage<L extends CompanyLabel>(L label, long entryCount) {
}
