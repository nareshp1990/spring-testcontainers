package com.integration.test;

import org.springframework.boot.SpringApplication;

public class TestSpringTestcontainersApplication {

	public static void main(String[] args) {
		SpringApplication.from(SpringTestcontainersApplication::main).with(TestcontainersConfiguration.class).run(args);
	}

}
