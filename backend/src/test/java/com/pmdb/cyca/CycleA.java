package com.pmdb.cyca;

import com.pmdb.cycb.CycleB;

/** Half of a package cycle; only used by ArchitectureTest.theRulesCatchViolations. */
@SuppressWarnings("unused")
public class CycleA {

	CycleB other;

}
