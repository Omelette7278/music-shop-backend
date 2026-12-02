package com.omelette.musicshopbackend;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
@MapperScan("com.omelette.musicshopbackend.mapper")
public class MusicShopBackendApplication {

    public static void main(String[] args) {
        SpringApplication.run(MusicShopBackendApplication.class, args);
    }

}
