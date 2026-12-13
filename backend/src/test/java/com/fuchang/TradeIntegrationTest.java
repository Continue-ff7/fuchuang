package com.fuchang;

import com.fuchang.common.BusinessException;
import com.fuchang.config.AuthProperties;
import com.fuchang.config.EventCacheProperties;
import com.fuchang.mapper.EventMapper;
import com.fuchang.dto.BookingDTO;
import com.fuchang.dto.EventFormDTO;
import com.fuchang.dto.LoginFormDTO;
import com.fuchang.dto.RegisterFormDTO;
import com.fuchang.dto.SmsLoginDTO;
import com.fuchang.dto.TicketTypeDTO;
import com.fuchang.service.IEventService;
import com.fuchang.service.IEventCacheService;
import com.fuchang.service.impl.EventCacheServiceImpl;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fuchang.service.IOrderService;
import com.fuchang.service.IUserService;
import com.fuchang.task.OrderExpiryTask;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import org.mybatis.spring.SqlSessionTemplate;
import org.redisson.Redisson;
import org.redisson.api.RedissonClient;
import org.redisson.api.RLock;
import org.redisson.config.Config;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.test.web.servlet.MockMvc;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties={"app.seed-demo=false","app.close-scan-ms=3600000"})
@AutoConfigureMockMvc
@ActiveProfiles("test")
class TradeIntegrationTest {
    @Autowired MockMvc mvc;
    @Autowired IOrderService orders;
    @Autowired IEventService events;
    @Autowired IUserService auth;
    @Autowired JdbcTemplate jdbc;
    @Autowired StringRedisTemplate redis;
    @Autowired AuthProperties authProperties;
    @Autowired EventCacheProperties cacheProperties;
    @Autowired IEventCacheService eventCache;
    @Autowired RedissonClient redisson;
    @Autowired ObjectMapper objectMapper;
    @Autowired SqlSessionTemplate sqlSession;
    @Autowired PlatformTransactionManager transactionManager;
    @MockitoSpyBean EventMapper eventMapper;
    @Autowired PasswordEncoder encoder;
    @Autowired OrderExpiryTask expiryTask;
    long typeId;

    @BeforeEach
    void setup() {
        var authKeys = redis.keys(authProperties.getKeyPrefix() + "*");
        if (authKeys != null && !authKeys.isEmpty()) redis.delete(authKeys);
        var cacheKeys = redis.keys(cacheProperties.getKeyPrefix() + "*");
        if (cacheKeys != null && !cacheKeys.isEmpty()) redis.delete(cacheKeys);
        for(String table:List.of("fc_stock_log","fc_ticket","fc_order","fc_ticket_type","fc_event","fc_user")) jdbc.update("DELETE FROM "+table);
        for(int i=1;i<=15;i++) jdbc.update("INSERT INTO fc_user(id,phone,nickname,password_hash,role,created_at) VALUES(?,?,?,?,?,?)",i,"1380000"+String.format("%04d",i),"user"+i,encoder.encode("testPassword"),i==1||i==15?"ORGANIZER":"USER",LocalDateTime.now());
        jdbc.execute("ALTER TABLE fc_user ALTER COLUMN id RESTART WITH 100");
        LocalDateTime now=LocalDateTime.now(ZoneId.of("Asia/Shanghai"));
        var event=events.create(1,new EventFormDTO("集成测试活动","沙龙","上海","测试场馆","测试地址","活动介绍",now.plusMinutes(30),now.plusHours(3),now.minusHours(1),now.plusMinutes(20),List.of(new TicketTypeDTO("普通票",1000,5,2))));
        long eventId=event.getId();
        events.publish(eventId,1);
        typeId=jdbc.queryForObject("SELECT id FROM fc_ticket_type WHERE event_id=?",Long.class,eventId);
    }

    private BookingDTO request(int quantity) { return new BookingDTO(typeId,quantity,UUID.randomUUID().toString()); }
    private int stock() { return jdbc.queryForObject("SELECT available_stock FROM fc_ticket_type WHERE id=?",Integer.class,typeId); }

    private long eventId() {
        return jdbc.queryForObject("SELECT event_id FROM fc_ticket_type WHERE id=?", Long.class, typeId);
    }

    /** 同时从两个独立 Redisson 客户端发起请求，模拟多实例访问同一 Redis。 */
    @Test
    void concurrentColdReadsAcrossTwoClientsRebuildBaseDetailOnlyOnce() throws Exception {
        long id = eventId();
        clearInvocations(eventMapper);
        doAnswer(invocation -> {
            Thread.sleep(250);
            // Mapper 是动态代理接口；通过真实 MyBatis 会话执行 SQL，不能 callRealMethod。
            return sqlSession.selectOne("com.fuchang.mapper.EventMapper.selectDetail", Map.of("id", id));
        }).when(eventMapper).selectDetail(id);
        RedissonClient other = Redisson.create(new Config(redisson.getConfig()));
        var pool = Executors.newFixedThreadPool(12);
        try {
            IEventCacheService otherCache = new EventCacheServiceImpl(redis, objectMapper,
                    eventMapper, cacheProperties, other);
            CountDownLatch ready = new CountDownLatch(12);
            CountDownLatch start = new CountDownLatch(1);
            List<Future<Long>> results = new ArrayList<>();
            for (int i = 0; i < 12; i++) {
                IEventCacheService target = i % 2 == 0 ? eventCache : otherCache;
                results.add(pool.submit(() -> {
                    ready.countDown();
                    assertTrue(start.await(5, TimeUnit.SECONDS));
                    return target.getDetail(id).getId();
                }));
            }
            assertTrue(ready.await(5, TimeUnit.SECONDS));
            start.countDown();
            for (Future<Long> result : results) assertEquals(id, result.get(10, TimeUnit.SECONDS));
            verify(eventMapper, times(1)).selectDetail(id);
            assertFalse(redisson.getLock(cacheProperties.getLockKeyPrefix() + id).isLocked());
        } finally {
            pool.shutdownNow();
            other.shutdown();
        }
    }

    @Test
    void concurrentMissingIdRebuildsNegativeCacheOnlyOnce() throws Exception {
        long id = 987654320L;
        clearInvocations(eventMapper);
        doAnswer(invocation -> {
            Thread.sleep(200);
            return sqlSession.selectOne("com.fuchang.mapper.EventMapper.selectDetail", Map.of("id", id));
        }).when(eventMapper).selectDetail(id);
        var pool = Executors.newFixedThreadPool(8);
        CountDownLatch start = new CountDownLatch(1);
        try {
            List<Future<Boolean>> results = new ArrayList<>();
            for (int i = 0; i < 8; i++) results.add(pool.submit(() -> {
                assertTrue(start.await(5, TimeUnit.SECONDS));
                return eventCache.getDetail(id) == null;
            }));
            start.countDown();
            for (Future<Boolean> result : results) assertTrue(result.get(10, TimeUnit.SECONDS));
            verify(eventMapper, times(1)).selectDetail(id);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void lockTimeoutNeverFallsThroughToDatabaseAndOtherIdsRemainAvailable() throws Exception {
        long id = eventId();
        RLock held = redisson.getLock(cacheProperties.getLockKeyPrefix() + id);
        held.lock();
        var pool = Executors.newSingleThreadExecutor();
        long original = cacheProperties.getLockWaitMillis();
        cacheProperties.setLockWaitMillis(150);
        clearInvocations(eventMapper);
        try {
            Future<Integer> result = pool.submit(() ->
                    assertThrows(BusinessException.class, () -> eventCache.getDetail(id)).status());
            assertEquals(503, result.get(5, TimeUnit.SECONDS));
            verify(eventMapper, never()).selectDetail(id);
            assertTrue(held.isHeldByCurrentThread());
            // 另一个活动使用另一把锁，不被当前活动阻塞。
            assertNull(eventCache.getDetail(987654319L));
            verify(eventMapper).selectDetail(987654319L);
        } finally {
            cacheProperties.setLockWaitMillis(original);
            held.unlock();
            pool.shutdownNow();
        }
    }

    @Test
    void cacheHitDoesNotWaitForRebuildLock() throws Exception {
        long id = eventId();
        eventCache.getDetail(id);
        RLock held = redisson.getLock(cacheProperties.getLockKeyPrefix() + id);
        held.lock();
        clearInvocations(eventMapper);
        var pool = Executors.newSingleThreadExecutor();
        try {
            assertEquals(id, pool.submit(() -> eventCache.getDetail(id).getId()).get(2, TimeUnit.SECONDS));
            verify(eventMapper, never()).selectDetail(id);
        } finally {
            held.unlock();
            pool.shutdownNow();
        }
    }

    @Test
    void databaseFailureReleasesRebuildLockAndNextRequestCanRecover() {
        long id = eventId();
        AtomicBoolean failFirst = new AtomicBoolean(true);
        doAnswer(invocation -> {
            if (failFirst.getAndSet(false)) throw new IllegalStateException("模拟数据库加载失败");
            return sqlSession.selectOne("com.fuchang.mapper.EventMapper.selectDetail", Map.of("id", id));
        }).when(eventMapper).selectDetail(id);
        assertThrows(IllegalStateException.class, () -> eventCache.getDetail(id));
        assertFalse(redisson.getLock(cacheProperties.getLockKeyPrefix() + id).isLocked());
        assertEquals(id, eventCache.getDetail(id).getId());
    }

    @Test
    @SuppressWarnings("unchecked")
    void redisReadFailureDoesNotCauseUnprotectedDatabaseFallback() {
        StringRedisTemplate brokenRedis = mock(StringRedisTemplate.class);
        ValueOperations<String, String> values = mock(ValueOperations.class);
        when(brokenRedis.opsForValue()).thenReturn(values);
        when(values.get(anyString())).thenThrow(new RedisConnectionFailureException("模拟连接失败"));
        IEventCacheService brokenCache = new EventCacheServiceImpl(brokenRedis, objectMapper,
                eventMapper, cacheProperties, redisson);
        clearInvocations(eventMapper);
        assertEquals(503, assertThrows(BusinessException.class, () -> brokenCache.getDetail(123)).status());
        verify(eventMapper, never()).selectDetail(anyLong());
    }

    @Test
    void eventDetailCacheAvoidsRepeatedBaseQueryAndHasRandomTtl() {
        long id = eventId();
        clearInvocations(eventMapper);
        assertEquals(id, events.detail(id, null).getId());
        assertEquals(id, events.detail(id, null).getId());
        verify(eventMapper, times(1)).selectDetail(id);
        String key = cacheProperties.getKeyPrefix() + id;
        long ttl = redis.getExpire(key);
        assertTrue(ttl > 0 && ttl >= cacheProperties.getTtlSeconds() - 2);
        assertTrue(ttl <= cacheProperties.getTtlSeconds() + cacheProperties.getJitterSeconds());
        String json = redis.opsForValue().get(key);
        assertTrue(json.contains("集成测试活动"));
        // 缓存基础信息，不缓存这次请求查询的实时票务信息。
        assertTrue(json.contains("\"tickets\":null"));
        assertTrue(json.contains("\"available_stock\":null"));
    }

    @Test
    void missingEventIsNegativeCachedAndExpiryReloadsDatabase() {
        long missingId = 987654321L;
        clearInvocations(eventMapper);
        assertThrows(BusinessException.class, () -> events.detail(missingId, null));
        assertThrows(BusinessException.class, () -> events.detail(missingId, null));
        verify(eventMapper, times(1)).selectDetail(missingId);
        String key = cacheProperties.getKeyPrefix() + missingId;
        assertEquals("", redis.opsForValue().get(key));
        assertTrue(redis.getExpire(key) <= cacheProperties.getNullTtlSeconds());
        redis.expire(key, Duration.ZERO);
        assertThrows(BusinessException.class, () -> events.detail(missingId, null));
        verify(eventMapper, times(2)).selectDetail(missingId);
    }

    @Test
    void cachedEventStillReturnsLiveStockAndPaidOrders() {
        long id = eventId();
        assertEquals(5, events.detail(id, null).getAvailableStock());
        var order = orders.book(2, request(1));
        orders.pay(2, order.getId());
        var detail = events.detail(id, null);
        assertEquals(4, detail.getAvailableStock());
        assertEquals(4, detail.getTickets().get(0).getAvailableStock());
        assertEquals(1L, detail.getPaidOrders());
    }

    @Test
    void draftPreviewNeverLeaksIntoPublicCacheAndPublishEvictsAfterCommit() {
        long id = eventId();
        jdbc.update("UPDATE fc_event SET status='DRAFT' WHERE id=?", id);
        String key = cacheProperties.getKeyPrefix() + id;
        assertEquals("DRAFT", events.detail(id, 1L).getStatus());
        assertFalse(redis.hasKey(key));
        assertEquals(404, assertThrows(BusinessException.class, () -> events.detail(id, null)).status());
        assertEquals(404, assertThrows(BusinessException.class, () -> events.detail(id, 15L)).status());
        assertFalse(redis.hasKey(key));
        // 模拟此前不存在时留下的空值缓存；提交前不能删，提交后必须删。
        redis.opsForValue().set(key, "", Duration.ofMinutes(1));
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            events.publish(id, 1);
            assertTrue(redis.hasKey(key));
        });
        assertFalse(redis.hasKey(key));
        assertEquals("PUBLISHED", events.detail(id, null).getStatus());
        assertTrue(redis.hasKey(key));
    }

    @Test
    void rolledBackPublishDoesNotEvictAndInvalidJsonCanRecover() {
        long id = eventId();
        String key = cacheProperties.getKeyPrefix() + id;
        jdbc.update("UPDATE fc_event SET status='DRAFT' WHERE id=?", id);
        redis.opsForValue().set(key, "", Duration.ofMinutes(1));
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            events.publish(id, 1);
            status.setRollbackOnly();
        });
        assertEquals("", redis.opsForValue().get(key));
        assertEquals("DRAFT", jdbc.queryForObject("SELECT status FROM fc_event WHERE id=?", String.class, id));
        events.publish(id, 1);
        redis.opsForValue().set(key, "not-json", Duration.ofMinutes(1));
        assertEquals(id, events.detail(id, null).getId());
        assertTrue(redis.opsForValue().get(key).startsWith("{"));
    }

    @Test
    void normalCacheExpiresAndReloadsUpdatedBaseData() {
        long id = eventId();
        String original = events.detail(id, null).getTitle();
        jdbc.update("UPDATE fc_event SET title='数据库中已变更' WHERE id=?", id);
        assertEquals(original, events.detail(id, null).getTitle());
        redis.expire(cacheProperties.getKeyPrefix() + id, Duration.ZERO);
        assertEquals("数据库中已变更", events.detail(id, null).getTitle());
        assertEquals(400, assertThrows(BusinessException.class, () -> events.detail(-1, null)).status());
    }

    private String sentCode(String phone) {
        return redis.opsForHash().get(authProperties.getKeyPrefix() + "code:" + phone, "code").toString();
    }

    @Test
    void smsFirstLoginCreatesUserAndConsumesCodeOnce() {
        String phone = "13900000999";
        auth.sendCode(phone, "127.0.0.1");
        String code = sentCode(phone);
        assertEquals(6, code.length());
        var login = auth.smsLogin(new SmsLoginDTO(phone, code));
        assertEquals("USER", login.user().role());
        assertEquals(phone, login.user().phone());
        assertNull(jdbc.queryForObject("SELECT password_hash FROM fc_user WHERE phone=?", String.class, phone));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM fc_user WHERE phone=?", Integer.class, phone));
        assertNotNull(auth.authenticate(login.token()));
        assertThrows(BusinessException.class, () -> auth.smsLogin(new SmsLoginDTO(phone, code)));
    }

    @Test
    void smsAndPasswordLoginUseSameExistingAccountAndRole() {
        for (String phone : List.of("13800000001", "13800000002")) {
            var password = auth.login(new LoginFormDTO(phone, "testPassword"));
            auth.sendCode(phone, "127.0.0.1");
            var sms = auth.smsLogin(new SmsLoginDTO(phone, sentCode(phone)));
            assertEquals(password.user(), sms.user());
            assertNotNull(auth.authenticate(password.token()));
            assertNotNull(auth.authenticate(sms.token()));
        }
        assertEquals(15, jdbc.queryForObject("SELECT COUNT(*) FROM fc_user", Integer.class));
    }

    @Test
    void sendingCodeIsRateLimitedAndWrongAttemptsInvalidateIt() {
        String phone = "13800000002";
        auth.sendCode(phone, "127.0.0.1");
        String code = sentCode(phone);
        BusinessException resend = assertThrows(BusinessException.class, () -> auth.sendCode(phone, "127.0.0.1"));
        assertEquals(429, resend.status());
        assertEquals(code, sentCode(phone));
        String wrong = "000000".equals(code) ? "111111" : "000000";
        for (int attempt = 1; attempt <= 5; attempt++) {
            BusinessException error = assertThrows(BusinessException.class, () -> auth.smsLogin(new SmsLoginDTO(phone, wrong)));
            assertEquals(attempt == 5 ? 429 : 400, error.status());
        }
        assertFalse(redis.hasKey(authProperties.getKeyPrefix() + "code:" + phone));
        assertThrows(BusinessException.class, () -> auth.smsLogin(new SmsLoginDTO(phone, code)));
    }

    @Test
    void expiredCodeCannotLoginAndCodeEndpointValidatesPhone() throws Exception {
        mvc.perform(post("/api/auth/code").contentType(MediaType.APPLICATION_JSON).content("{\"phone\":\"invalid\"}"))
                .andExpect(status().isBadRequest());
        String phone = "13800000002";
        mvc.perform(post("/api/auth/code").contentType(MediaType.APPLICATION_JSON).content("{\"phone\":\"" + phone + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.retryAfterSeconds").value(60))
                .andExpect(jsonPath("$.data.code").doesNotExist());
        String code = sentCode(phone);
        assertTrue(redis.getExpire(authProperties.getKeyPrefix() + "code:" + phone) > 0);
        redis.expire(authProperties.getKeyPrefix() + "code:" + phone, Duration.ZERO);
        mvc.perform(post("/api/auth/sms-login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"phone\":\"" + phone + "\",\"code\":\"" + code + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false));
    }

    @Test
    void redisHashSessionRefreshesAndLogoutRevokesOnlyThatToken() throws Exception {
        var first = auth.login(new LoginFormDTO("13800000002", "testPassword"));
        var second = auth.login(new LoginFormDTO("13800000002", "testPassword"));
        String key = authProperties.getKeyPrefix() + "token:" + first.token();
        assertEquals("2", redis.opsForHash().get(key, "id"));
        assertFalse(redis.opsForHash().hasKey(key, "password_hash"));
        redis.expire(key, Duration.ofSeconds(3));
        mvc.perform(get("/api/auth/me").header("Authorization", first.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(2));
        assertTrue(redis.getExpire(key) > 1700);
        mvc.perform(post("/api/auth/logout").header("Authorization", "Bearer " + first.token()))
                .andExpect(status().isOk());
        mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + first.token()))
                .andExpect(status().isUnauthorized());
        assertNotNull(auth.authenticate(second.token()));
        redis.expire(authProperties.getKeyPrefix() + "token:" + second.token(), Duration.ZERO);
        assertNull(auth.authenticate(second.token()));
    }

    @Test
    void concurrentSmsReplayOnlyLogsInOnce() throws Exception {
        String phone = "13900000888";
        auth.sendCode(phone, "127.0.0.1");
        String code = sentCode(phone);
        var start = new CountDownLatch(1);
        var pool = Executors.newFixedThreadPool(6);
        try {
            List<Future<Boolean>> results = new ArrayList<>();
            for (int attempt = 0; attempt < 6; attempt++) {
                results.add(pool.submit(() -> {
                    start.await();
                    try {
                        auth.smsLogin(new SmsLoginDTO(phone, code));
                        return true;
                    } catch (BusinessException error) {
                        return false;
                    }
                }));
            }
            start.countDown();
            int successes = 0;
            for (var result : results) if (result.get()) successes++;
            assertEquals(1, successes);
            assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM fc_user WHERE phone=?", Integer.class, phone));
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void passwordRegistrationCommitsAccountAndCreatesRedisSession() {
        var result = auth.register(new RegisterFormDTO("13900000777", "新观众", "newPassword"));
        assertEquals("USER", result.user().role());
        assertNotNull(auth.authenticate(result.token()));
        assertTrue(encoder.matches("newPassword", jdbc.queryForObject("SELECT password_hash FROM fc_user WHERE phone=?", String.class, "13900000777")));
    }

    @Test
    void organizerCannotUseBuyerEndpointsOrChangeBuyerOrder() throws Exception {
        String id = orders.book(2, request(1)).getId();
        String token = auth.login(new LoginFormDTO("13800000001", "testPassword")).token();
        String authorization = "Bearer " + token;
        mvc.perform(post("/api/orders").header("Authorization", authorization)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"ticketTypeId\":" + typeId + ",\"quantity\":1,\"requestKey\":\"forbidden-order\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.success").value(false));
        for (String path : List.of("/api/orders", "/api/orders/" + id)) {
            mvc.perform(get(path).header("Authorization", authorization))
                    .andExpect(status().isForbidden());
        }
        for (String action : List.of("pay", "cancel")) {
            mvc.perform(post("/api/orders/" + id + "/" + action).header("Authorization", authorization))
                    .andExpect(status().isForbidden());
        }
        BusinessException error = assertThrows(BusinessException.class, () -> orders.book(1, request(1)));
        assertEquals(403, error.status());
        assertEquals(4, stock());
        assertEquals("PENDING", orders.detail(2, id).getStatus());
    }

    @Test
    void userCannotPublishOrCheckInEvenWhenCallingServiceDirectly() throws Exception {
        String token = auth.login(new LoginFormDTO("13800000002", "testPassword")).token();
        for (String path : List.of("/api/organizer/events", "/api/organizer/check-in")) {
            mvc.perform(post(path).header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON).content("{}"))
                    .andExpect(status().isForbidden());
        }
        long eventId = jdbc.queryForObject("SELECT event_id FROM fc_ticket_type WHERE id=?", Long.class, typeId);
        BusinessException publish = assertThrows(BusinessException.class, () -> events.publish(eventId, 2));
        BusinessException checkIn = assertThrows(BusinessException.class, () -> orders.checkIn(2, "any-code"));
        assertEquals(403, publish.status());
        assertEquals(403, checkIn.status());
    }

    @Test
    void publicApiWrapsTypedDataAndKeepsDateTimezone() throws Exception {
        mvc.perform(get("/api/events"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data[0].title").value("集成测试活动"))
                .andExpect(jsonPath("$.data[0].starts_at").value(Matchers.endsWith("+08:00")));
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"phone\":\"13800000002\",\"password\":\"testPassword\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.token").isString())
                .andExpect(jsonPath("$.data.user.id").value(2))
                .andExpect(jsonPath("$.data.user.password_hash").doesNotExist());
    }

    @Test
    void authenticationAndValidationErrorsUseResult() throws Exception {
        mvc.perform(get("/api/orders"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.errorMsg").value("请先登录"));
        String token=auth.login(new LoginFormDTO("13800000002","testPassword")).token();
        mvc.perform(get("/api/organizer/events").header("Authorization","Bearer "+token))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.success").value(false));
        mvc.perform(post("/api/orders").header("Authorization","Bearer "+token)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"ticketTypeId\":1,\"quantity\":0}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.errorMsg").isString());
    }

    @Test
    void voidAndBusinessErrorResponsesUseResult() throws Exception {
        String token=auth.login(new LoginFormDTO("13800000002","testPassword")).token();
        String id=orders.book(2,request(1)).getId();
        mvc.perform(post("/api/orders/"+id+"/cancel").header("Authorization","Bearer "+token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));
        mvc.perform(post("/api/orders/"+id+"/pay").header("Authorization","Bearer "+token))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.errorMsg").value("订单已关闭"));
    }

    @Test
    void bookingAndPaymentAreIdempotent() {
        var request=request(2);
        var order=orders.book(2,request);
        assertEquals(order.getId(),orders.book(2,request).getId());
        assertEquals(3,stock());
        String id=order.getId().toString();
        orders.pay(2,id); orders.pay(2,id);
        assertEquals(2,jdbc.queryForObject("SELECT COUNT(*) FROM fc_ticket WHERE order_id=?",Integer.class,id));
        assertEquals(1,jdbc.queryForObject("SELECT COUNT(*) FROM fc_stock_log WHERE order_id=? AND action='CONFIRM'",Integer.class,id));
    }

    @Test
    void cancellationReleasesExactlyOnceAndRestoresLimit() {
        String id=orders.book(2,request(2)).getId();
        orders.cancel(2,id); orders.cancel(2,id); orders.closeExpired(id);
        assertEquals(5,stock());
        orders.book(2,request(2));
        assertEquals(3,stock());
    }

    @Test
    void expiredPaymentClosesAndDoesNotIssueTickets() {
        String id=orders.book(2,request(1)).getId();
        jdbc.update("UPDATE fc_order SET expires_at=? WHERE id=?",LocalDateTime.now().minusDays(1),id);
        assertEquals("CLOSED",orders.pay(2,id).getStatus());
        assertEquals(5,stock());
        assertEquals(0,jdbc.queryForObject("SELECT COUNT(*) FROM fc_ticket WHERE order_id=?",Integer.class,id));
    }

    @Test
    void expiryScanClosesOnlyExpiredOrdersAndCanRepeat() {
        String expired=orders.book(2,request(1)).getId();
        String live=orders.book(3,request(1)).getId();
        jdbc.update("UPDATE fc_order SET expires_at=? WHERE id=?",LocalDateTime.now().minusDays(1),expired);
        expiryTask.closeExpired(); expiryTask.closeExpired();
        assertEquals("CLOSED",orders.detail(2,expired).getStatus());
        assertEquals("PENDING",orders.detail(3,live).getStatus());
        assertEquals(4,stock());
    }

    @Test
    void anotherUserCannotAccessOrPayAnOrder() {
        String id=orders.book(2,request(1)).getId();
        assertThrows(BusinessException.class,()->orders.detail(3,id));
        assertThrows(BusinessException.class,()->orders.pay(3,id));
        assertThrows(BusinessException.class,()->orders.cancel(3,id));
    }

    @Test
    void checkInIsIdempotentAndChecksOwnership() {
        String id=orders.book(2,request(1)).getId();
        orders.pay(2,id);
        String code=jdbc.queryForObject("SELECT code FROM fc_ticket WHERE order_id=?",String.class,id);
        assertThrows(BusinessException.class,()->orders.checkIn(15,code));
        assertEquals(false,orders.checkIn(1,code).alreadyUsed());
        assertEquals(true,orders.checkIn(1,code).alreadyUsed());
    }

    @Test
    void concurrentBuyersCannotOversell() throws Exception {
        var pool=Executors.newFixedThreadPool(10);
        var start=new CountDownLatch(1);
        List<Future<Boolean>> results=new ArrayList<>();
        try {
            for(long user=2;user<=11;user++) {
                long userId=user;
                results.add(pool.submit(()-> { start.await(); try { orders.book(userId,request(1)); return true; } catch(BusinessException e) { assertEquals("余票不足",e.getMessage()); return false; } }));
            }
            start.countDown();
            int successes=0;
            for(var result:results) if(result.get()) successes++;
            assertEquals(5,successes); assertEquals(0,stock());
            assertEquals(5,jdbc.queryForObject("SELECT SUM(quantity) FROM fc_order",Integer.class));
        } finally { pool.shutdownNow(); }
    }

    @Test
    void concurrentRequestsEnforceUserLimit() throws Exception {
        var pool=Executors.newFixedThreadPool(4);
        var start=new CountDownLatch(1);
        try {
            List<Future<Boolean>> results=new ArrayList<>();
            for(int i=0;i<4;i++) results.add(pool.submit(()-> { start.await(); try { orders.book(2,request(1)); return true; } catch(BusinessException e) { return false; } }));
            start.countDown();
            int successes=0; for(var result:results) if(result.get()) successes++;
            assertEquals(2,successes); assertEquals(3,stock());
        } finally { pool.shutdownNow(); }
    }

    @Test
    void paymentAndCancelRaceEndsInConsistentState() throws Exception {
        String id=orders.book(2,request(1)).getId();
        var pool=Executors.newFixedThreadPool(2);
        var start=new CountDownLatch(1);
        try {
            var pay=pool.submit(()-> { start.await(); try { orders.pay(2,id); } catch(BusinessException ignored) { } return null; });
            var cancel=pool.submit(()-> { start.await(); try { orders.cancel(2,id); } catch(BusinessException ignored) { } return null; });
            start.countDown(); pay.get(); cancel.get();
            String status=jdbc.queryForObject("SELECT status FROM fc_order WHERE id=?",String.class,id);
            assertEquals("PAID".equals(status)?4:5,stock());
            assertEquals("PAID".equals(status)?1:0,jdbc.queryForObject("SELECT COUNT(*) FROM fc_ticket WHERE order_id=?",Integer.class,id));
        } finally { pool.shutdownNow(); }
    }
}
