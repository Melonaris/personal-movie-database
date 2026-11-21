package com.pmdb.controller;

import com.pmdb.security.FullAccessOnly;
import org.springframework.boot.test.context.TestComponent;
import org.springframework.web.bind.annotation.RestController;

/**
 * A full-only controller that the normal handler mapping would see too; only used by
 * ArchitectureTest.theRulesCatchViolations. {@code @TestComponent} keeps it out of the test contexts' component scan.
 */
@TestComponent
@FullAccessOnly
@RestController
public class BadFullAccessController {
}
