package com.datamask;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
@MapperScan("com.datamask.mapper")
public class DataMaskApplication {

    public static void main(String[] args) {
        SpringApplication.run(DataMaskApplication.class, args);
    }
}
