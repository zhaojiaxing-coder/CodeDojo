package dev.codedojo.config;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.context.annotation.Configuration;

@Configuration
@MapperScan("dev.codedojo.mapper")
public class MybatisConfig {
}
