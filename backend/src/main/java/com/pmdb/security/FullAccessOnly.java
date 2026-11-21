package com.pmdb.security;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.springframework.stereotype.Component;
import org.springframework.web.bind.annotation.ResponseBody;

/**
 * A REST controller whose endpoints only a full session can use (docs/architecture.md → "Normal and full build",
 * API surface). Use it instead of {@code @RestController}: it is not a {@code @Controller}, so the normal handler
 * mapping never sees these endpoints, and {@link FullAccessHandlerMapping} serves them to full sessions only. For
 * everyone else their paths don't exist: the answer is exactly an unknown path's (a bare 404 with a session, a bare
 * 401 without), never a 403 or a 405.
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Documented
@Component
@ResponseBody
public @interface FullAccessOnly {
}
