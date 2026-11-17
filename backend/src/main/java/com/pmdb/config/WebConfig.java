package com.pmdb.config;

import com.pmdb.auth.SessionContextArgumentResolver;
import com.pmdb.auth.VisibilityJpaDialect;
import java.util.List;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.orm.jpa.AbstractEntityManagerFactoryBean;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/** MVC and JPA wiring for hidden mode. */
@Configuration
public class WebConfig implements WebMvcConfigurer {

	@Override
	public void addArgumentResolvers(List<HandlerMethodArgumentResolver> resolvers) {
		resolvers.add(new SessionContextArgumentResolver());
	}

	/** Installs {@link VisibilityJpaDialect} on the entity manager factory, before it initializes. */
	@Bean
	static BeanPostProcessor visibilityJpaDialectInstaller() {
		return new BeanPostProcessor() {
			@Override
			public Object postProcessBeforeInitialization(Object bean, String beanName) {
				if (bean instanceof AbstractEntityManagerFactoryBean emf) {
					emf.setJpaDialect(new VisibilityJpaDialect());
				}
				return bean;
			}
		};
	}

}
