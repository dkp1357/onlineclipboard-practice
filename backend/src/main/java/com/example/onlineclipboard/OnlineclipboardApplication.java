package com.example.onlineclipboard;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class OnlineclipboardApplication {

	public static void main(String[] args) {
		SpringApplication.run(OnlineclipboardApplication.class, args);
	}

}
