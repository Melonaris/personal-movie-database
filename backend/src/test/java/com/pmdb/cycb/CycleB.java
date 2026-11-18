package com.pmdb.cycb;

import com.pmdb.cyca.CycleA;

/** Other half of a package cycle; only used by ArchitectureTest.theRulesCatchViolations. */
@SuppressWarnings("unused")
public class CycleB {

	CycleA other;

}
