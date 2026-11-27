package com.pmdb.controller.dto.cast;

/**
 * One actor picture task (step 25, plan.md → Feature 16): the actor in the session's shape ({@link PersonResponse};
 * full mode {@link FullPersonResponse} with {@code hidden}) and the count of live entries the session can see with a
 * role of it.
 */
public record PictureTaskResponse(PersonView person, long entryCount) {
}
