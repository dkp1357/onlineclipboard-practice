package com.example.onlineclipboard;

import org.springframework.boot.SpringApplication;

public class TestOnlineClipboardApplication {

    public static void main(String[] args) {
        SpringApplication.from(OnlineclipboardApplication::main).with(TestcontainersConfiguration.class).run(args);
    }
}
