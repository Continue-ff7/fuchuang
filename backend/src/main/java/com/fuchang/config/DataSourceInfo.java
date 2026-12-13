package com.fuchang.config;

import java.sql.Connection;
import java.util.Arrays;
import javax.sql.DataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

/** 启动时明确记录当前数据库类型，便于检查配置是否生效。 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class DataSourceInfo implements ApplicationRunner {
    private static final Logger LOG = LoggerFactory.getLogger(DataSourceInfo.class);
    private final DataSource dataSource;
    private final Environment environment;

    public DataSourceInfo(DataSource dataSource, Environment environment) {
        this.dataSource = dataSource;
        this.environment = environment;
    }

    /** Spring Boot 启动后自动执行，输出实际 profile 和数据库产品名称。 */
    @Override
    public void run(ApplicationArguments arguments) throws Exception {
        String[] profiles = environment.getActiveProfiles();
        if (profiles.length == 0) {
            profiles = environment.getDefaultProfiles();
        }
        try (Connection connection = dataSource.getConnection()) {
            LOG.info("赴场数据源已启用：profiles={}, database={}", Arrays.toString(profiles),
                    connection.getMetaData().getDatabaseProductName());
        }
    }
}
