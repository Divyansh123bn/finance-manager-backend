package com.financemanager;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest(properties = {
		"spring.mongodb.uri=mongodb://localhost:27017/finance_manager_test",
		"spring.data.mongodb.auto-index-creation=false",
		"app.jwt.secret=test-secret-test-secret-test-secret-123456"
})
class FinanceManagerBackendApplicationTests {

	@Test
	void contextLoads() {
	}

}
