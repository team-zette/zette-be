package com.zette.backend;

import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import com.zette.backend.global.security.ActiveUserInterceptor;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest
class ZetteBeApplicationTests {

	@Autowired
	private ApplicationContext applicationContext;

	@Test
	void contextLoads() {
	}

	@Test
	void registersActiveUserInterceptor() {
		assertThat(applicationContext.getBeansOfType(ActiveUserInterceptor.class)).hasSize(1);
	}

}
