package com.fuchang.config;

import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.databind.SerializerProvider;
import com.fasterxml.jackson.databind.ser.std.StdSerializer;
import java.io.IOException;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import org.springframework.boot.autoconfigure.jackson.Jackson2ObjectMapperBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class JacksonConfig {
    /** 配置 HTTP JSON 的本地时间输出，附加上海时区偏移以供浏览器解析。 */
    @Bean
    Jackson2ObjectMapperBuilderCustomizer localDateTimeSerializer() {
        return builder -> builder.serializerByType(LocalDateTime.class, new ShanghaiDateTimeSerializer());
    }

    /** 数据库存储上海本地时间，对外带上时区，兼容不同时区的浏览器。 */
    private static class ShanghaiDateTimeSerializer extends StdSerializer<LocalDateTime> {
        ShanghaiDateTimeSerializer() {
            super(LocalDateTime.class);
        }

        /** 将数据库中的本地时间按 +08:00 偏移输出为 JSON 字符串。 */
        @Override
        public void serialize(LocalDateTime value, JsonGenerator generator, SerializerProvider provider)
                throws IOException {
            generator.writeString(value.atOffset(ZoneOffset.ofHours(8)).toString());
        }
    }
}
