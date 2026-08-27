package com.codedojo.config;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.context.annotation.Configuration;

@Configuration
@MapperScan("com.codedojo.mapper")
public class MybatisConfig {
}
