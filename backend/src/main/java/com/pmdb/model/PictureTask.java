package com.pmdb.model;

import com.pmdb.model.entity.Person;

/**
 * One actor picture task (step 25, plan.md → Feature 16): an actor the session can see with a role on a live entry it
 * can see, without a picture and without the unknown mark.
 *
 * @param person the actor
 * @param entryCount the live entries the session can see with a role of the actor (several roles on one entry count
 * once)
 */
public record PictureTask(Person person, long entryCount) {

	/** The page size when none is asked for. */
	public static final int DEFAULT_SIZE = 10;

}
