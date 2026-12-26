package com.fuchang;

import com.fuchang.mq.OrderConsumer;
import com.fuchang.mq.FeedConsumer;
import com.fuchang.service.IFeedPushService;
import com.fuchang.service.FeedPipeline;
import com.fuchang.service.IFeedReadService;
import com.fuchang.service.FeedStreams;
import com.fuchang.service.IProfileService;
import com.fuchang.task.FeedRecoveryTask;
import org.springframework.amqp.core.MessagePostProcessor;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import com.fuchang.service.PrivateStorage;
import com.fuchang.service.IMediaService;
import com.fuchang.service.IRedisAuthService;
import com.fuchang.dto.*;
import org.springframework.mock.web.MockMultipartFile;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import javax.imageio.ImageIO;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import com.fuchang.common.BusinessException;
import com.fuchang.service.IEarlyService;
import com.fuchang.service.IEarlyStockService;
import com.fuchang.service.IEarlyTransactionsService;
import com.fuchang.service.IEarlyRequestService;
import com.fuchang.task.EarlyRecoveryTask;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import com.fuchang.config.AuthProperties;
import com.fuchang.config.EventCacheProperties;
import com.fuchang.mapper.EventMapper;
import com.fuchang.mapper.FeedMapper;
import com.fuchang.dto.BookingDTO;
import com.fuchang.dto.EventFormDTO;
import com.fuchang.dto.LoginFormDTO;
import com.fuchang.dto.RegisterFormDTO;
import com.fuchang.dto.SmsLoginDTO;
import com.fuchang.dto.TicketTypeDTO;
import com.fuchang.dto.UpdateEventDTO;
import com.fuchang.dto.CopyEventDTO;
import com.fuchang.service.IEventService;
import com.fuchang.service.IFollowService;
import com.fuchang.service.IFeedService;
import com.fuchang.vo.FeedItem;
import com.fuchang.service.IEventCacheService;
import com.fuchang.service.impl.EventCacheServiceImpl;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fuchang.service.IOrderService;
import com.fuchang.service.IUserService;
import com.fuchang.task.OrderExpiryTask;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import com.fuchang.service.IPointsService;
import com.fuchang.service.impl.SignBitmap;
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
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.BooleanSupplier;
import org.mybatis.spring.SqlSessionTemplate;
import org.redisson.Redisson;
import org.redisson.api.RedissonClient;
import org.redisson.api.RLock;
import org.redisson.config.Config;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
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
import org.springframework.test.web.servlet.result.MockMvcResultMatchers;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties={"app.feed-batch-size=2","app.seed-demo=false","app.close-scan-ms=3600000"})
@AutoConfigureMockMvc
@ActiveProfiles("test")
class TradeIntegrationTest {
    @Autowired MockMvc mvc;
    @Autowired IOrderService orders;
    @Autowired IEventService events;
    @Autowired IFollowService follows;
    @Autowired IFeedService feeds;
    @Autowired IFeedReadService feedReads;
    @Autowired IProfileService profiles;
    @Autowired FeedStreams streams;
    @Autowired FeedConsumer feedConsumer;
    @Autowired FeedRecoveryTask feedRecovery;
    @Autowired IFeedPushService pushes;
    @MockitoSpyBean FeedPipeline pipeline;
    @Autowired IUserService auth;
    @Autowired JdbcTemplate jdbc;
    @Autowired StringRedisTemplate redis;
    @Autowired AuthProperties authProperties;
    @Autowired EventCacheProperties cacheProperties;
    @Autowired IEventCacheService eventCache;
    @Autowired RedissonClient redisson;
    @Autowired ObjectMapper objectMapper;
    @Autowired Clock clock;
    @Autowired @Qualifier("eventCacheRebuildExecutor") ThreadPoolTaskExecutor rebuildExecutor;
    @Autowired SqlSessionTemplate sqlSession;
    @Autowired PlatformTransactionManager transactionManager;
    @MockitoSpyBean EventMapper eventMapper;
    @MockitoSpyBean FeedMapper feedMapper;
    @Autowired PasswordEncoder encoder;
    @Autowired OrderExpiryTask expiryTask;
    long typeId;

    @Autowired EarlyRecoveryTask dispatcher;
    @Autowired OrderConsumer consumer;
    @MockitoBean RabbitTemplate rabbit;
    @Autowired IEarlyService early;
    @Autowired IEarlyStockService earlyStock;
    @Autowired IEarlyTransactionsService earlyTx;
    @Autowired IEarlyRequestService earlyRequestService;

    @MockitoBean PrivateStorage storage;
    @Autowired IMediaService media;
    @Autowired IRedisAuthService sessions;

    @Autowired IPointsService points;
    @Autowired SignBitmap signBitmap;

    @Test
    void pointsConcurrentSignAndRestore() throws Exception {
        LocalDate today = LocalDate.now(clock);
        for (int i = 1; i <= 6; i++) {
            jdbc.update("INSERT INTO fc_user_sign(user_id,sign_date) VALUES(2,?)", today.minusDays(i));
        }
        jdbc.update("INSERT INTO fc_point_account VALUES(2,30,?,6)", today.minusDays(1));
        assertEquals(6, points.overview(2, null).streak());
        var pool = Executors.newFixedThreadPool(6);
        try {
            List<Future<Integer>> results = new ArrayList<>();
            for (int i = 0; i < 6; i++) results.add(pool.submit(() -> points.sign(2)));
            int sum = 0;
            for (var result : results) sum += result.get(10, TimeUnit.SECONDS);
            assertEquals(25, sum);
        } finally {
            pool.shutdownNow();
        }
        var view = points.overview(2, null);
        assertEquals(55, view.balance());
        assertEquals(7, view.streak());
        assertEquals(1, view.records().size());
        String key = "fc:sign:2:" + YearMonth.from(today) + ":" + today.getDayOfMonth();
        assertTrue(redis.opsForValue().getBit(key, today.getDayOfMonth() - 1));
        redis.delete(key);
        assertEquals(view, points.overview(2, null));
        assertTrue(redis.hasKey(key));
        assertEquals(0, points.sign(2));
    }

    @Test
    void pointsAcrossLeapFebruaryAndYear() {
        LocalDate start = LocalDate.of(2023, 12, 31);
        LocalDate end = LocalDate.of(2024, 3, 1);
        for (LocalDate date = start; !date.isAfter(end); date = date.plusDays(1)) {
            jdbc.update("INSERT INTO fc_user_sign(user_id,sign_date) VALUES(3,?)", date);
        }
        assertEquals(62, signBitmap.streak(3, end, end, signBitmap.month(3, YearMonth.from(end), end)));
        assertEquals(61, signBitmap.streak(3, end, end.minusDays(1), 0));
        assertEquals(0, signBitmap.streak(3, end, end.minusDays(2), 0));
    }

    @Test
    void pointsRollbackAndPage() {
        LocalDate today = LocalDate.now(clock);
        // 人为制造流水唯一键冲突，验证先插入的签到行会同步回滚。
        jdbc.update("INSERT INTO fc_point_record(user_id,sign_date,points,bonus) VALUES(4,?,5,0)", today);
        assertThrows(org.springframework.dao.DuplicateKeyException.class, () -> points.sign(4));
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM fc_user_sign WHERE user_id=4", Integer.class));
        assertEquals(0, points.overview(4, null).balance());
        points.sign(5);
        for (int i = 1; i <= 10; i++) {
            jdbc.update("INSERT INTO fc_point_record(user_id,sign_date,points,bonus) VALUES(5,?,5,0)", today.minusDays(i));
        }
        var page = points.overview(5, null);
        assertTrue(page.more());
        assertEquals(10, page.records().size());
        var next = points.overview(5, page.records().get(9).date());
        assertEquals(today.minusDays(10), next.records().get(0).date());
        assertFalse(next.more());
    }

    @Test
    void pointsApiAndRoles() throws Exception {
        String org = auth.login(new LoginFormDTO("13800000001","testPassword")).token();
        String user = auth.login(new LoginFormDTO("13800000002","testPassword")).token();
        mvc.perform(get("/api/points")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/points/sign").header("Authorization",org)).andExpect(status().isForbidden());
        mvc.perform(post("/api/points/sign").header("Authorization",user)).andExpect(jsonPath("$.data").value(5));
        mvc.perform(get("/api/points").header("Authorization",user)).andExpect(jsonPath("$.data.balance").value(5));
    }

    @BeforeEach
    void setup() {
        for (String table : List.of("fc_point_record", "fc_point_account", "fc_user_sign")) {
            jdbc.update("DELETE FROM " + table);
        }
        var signKeys = redis.keys("fc:sign:*");
        if (signKeys != null && !signKeys.isEmpty()) redis.delete(signKeys);
        jdbc.update("DELETE FROM fc_feed_push_task");
        jdbc.update("DELETE FROM fc_feed_inbox");
        jdbc.update("DELETE FROM fc_feed");
        var briefKeys = redis.keys("fc:organizer:brief:*");
        if (briefKeys != null && !briefKeys.isEmpty()) redis.delete(briefKeys);
        var inboxKeys = redis.keys("fc:feed:*");
        if (inboxKeys != null && !inboxKeys.isEmpty()) redis.delete(inboxKeys);
        jdbc.update("DELETE FROM fc_follow");
        var followKeys = redis.keys("fc:follow:user:*");
        if (followKeys != null && !followKeys.isEmpty()) redis.delete(followKeys);
        jdbc.update("DELETE FROM fc_profile");
        jdbc.update("DELETE FROM fc_media");
        jdbc.update("DELETE FROM fc_early_qualification");
        jdbc.update("DELETE FROM fc_early_request");
        cacheProperties.setLocalEnabled(false);
        cacheProperties.setHotEventIds(List.of());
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

    @Test
    void followVisibilityAndVersionedIntersection() throws Exception {
        String a = auth.login(new LoginFormDTO("13800000002","testPassword")).token();
        String b = auth.login(new LoginFormDTO("13800000003","testPassword")).token();
        String org = auth.login(new LoginFormDTO("13800000001","testPassword")).token();
        String fans = "/api/social/1/fans";
        String common = "/api/follows/common/3";
        mvc.perform(get("/api/follows")).andExpect(status().isUnauthorized());
        mvc.perform(put("/api/follows/15").header("Authorization",org)).andExpect(status().isForbidden());
        mvc.perform(put("/api/follows/3").header("Authorization",a)).andExpect(status().isNotFound());
        mvc.perform(get(fans).header("Authorization",a)).andExpect(status().isForbidden());
        for (String token : List.of(a,a,b))
            mvc.perform(put("/api/follows/1").header("Authorization",token)).andExpect(status().isOk());
        mvc.perform(put("/api/follows/15").header("Authorization",b)).andExpect(status().isOk());
        mvc.perform(get("/api/social/1/status").header("Authorization",a))
                .andExpect(jsonPath("$.data.fans").value(2)).andExpect(jsonPath("$.data.following").value(true));
        mvc.perform(get(fans).header("Authorization",org)).andExpect(jsonPath("$.data.length()").value(2));
        mvc.perform(get(fans+"?before=3").header("Authorization",a))
                .andExpect(jsonPath("$.data[0].id").value(2)).andExpect(jsonPath("$.data[0].phone").doesNotExist());
        mvc.perform(get("/api/follows").header("Authorization",b)).andExpect(jsonPath("$.data.length()").value(2));
        mvc.perform(get(common).header("Authorization",a)).andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].id").value(1));
        String old = "fc:follow:user:2:v1";
        assertTrue(redis.opsForSet().isMember(old,"1"));
        redis.delete(old);
        mvc.perform(get(common).header("Authorization",a)).andExpect(jsonPath("$.data.length()").value(1));
        for (int i=0;i<2;i++)
            mvc.perform(delete("/api/follows/1").header("Authorization",a)).andExpect(status().isOk());
        assertFalse(redis.hasKey(old));
        redis.opsForSet().add(old,"_ready","1");
        mvc.perform(get(common).header("Authorization",a)).andExpect(jsonPath("$.data.length()").value(0));
        assertEquals(1L,redis.opsForSet().size("fc:follow:user:2:v2"));
        mvc.perform(get(fans).header("Authorization",a)).andExpect(status().isForbidden());
    }

    private void verifyFeedSent(long id) {
        verify(rabbit, timeout(3000)).convertAndSend(eq("fc.feed.direct"), eq("feed.push"),
                eq(Long.toString(id)), any(MessagePostProcessor.class), any(CorrelationData.class));
    }

    @Test
    void feedRetriesOnlyUncommittedBatchesAndIgnoresDuplicateMessages() {
        for (long fan : List.of(2L,4L,6L,8L,10L)) follows.change(fan,1,true);
        long event = feedDraft("分批恢复");
        events.publish(event,1);
        long id = jdbc.queryForObject("SELECT id FROM fc_feed WHERE event_id=?",Long.class,event);
        String message = Long.toString(id);
        verifyFeedSent(id);
        feedRecovery.recover();
        assertEquals(1,pushes.getById(id).getAttempts());
        AtomicBoolean fail = new AtomicBoolean(true);
        doAnswer(call -> {
            call.callRealMethod();
            if (fail.getAndSet(false)) throw new IllegalStateException("模拟写完第二批后断线");
            return null;
        }).when(pipeline).write(any(), eq(List.of(6L,8L)));
        assertThrows(IllegalStateException.class, () -> feedConsumer.receive(message));
        var task = pushes.getById(id);
        assertEquals("PENDING",task.getState());
        assertEquals(4L,task.getLastUserId());
        assertEquals(2,task.getDelivered());
        assertEquals(1,task.getFailures());
        assertEquals(1L,redis.opsForZSet().zCard(FeedPipeline.key(6)));
        assertFalse(redis.hasKey(FeedPipeline.key(10)));
        jdbc.update("UPDATE fc_feed_push_task SET next_send=0 WHERE feed_id=?",id);
        feedRecovery.recover();
        assertEquals(2,pushes.getById(id).getAttempts());
        feedConsumer.receive(message);
        feedConsumer.receive(message);
        verify(pipeline,times(1)).write(any(),eq(List.of(2L,4L)));
        verify(pipeline,times(2)).write(any(),eq(List.of(6L,8L)));
        verify(pipeline,times(1)).write(any(),eq(List.of(10L)));
        assertEquals("DONE",pushes.getById(id).getState());
        assertEquals(5,pushes.getById(id).getDelivered());
        assertFalse(pushes.claimSend(id));
        for (long user : List.of(2L,4L,6L,8L,10L)) {
            assertEquals(1L,redis.opsForZSet().zCard(FeedPipeline.key(user)));
            assertEquals(feeds.getById(id).getPublishedAt().doubleValue(),
                    redis.opsForZSet().score(FeedPipeline.key(user),message));
        }
    }

    @Test
    void feedExpiredWorkerCannotOverwriteNewOwner() {
        follows.change(2,1,true);
        long event = feedDraft("超时接管");
        events.publish(event,1);
        long id = jdbc.queryForObject("SELECT id FROM fc_feed WHERE event_id=?",Long.class,event);
        verifyFeedSent(id);
        String message = Long.toString(id);
        doAnswer(call -> {
            call.callRealMethod();
            feedConsumer.receive(message); // RUNNING 时的重复消息不能进入第二次分发
            jdbc.update("UPDATE fc_feed_push_task SET next_send=0 WHERE feed_id=?",id);
            feedRecovery.recover();
            return null;
        }).doCallRealMethod().when(pipeline).write(any(),anyList());
        feedConsumer.receive(message);
        assertEquals(0,pushes.getById(id).getDelivered());
        assertEquals("PENDING",pushes.getById(id).getState());
        feedConsumer.receive(message);
        assertEquals("DONE",pushes.getById(id).getState());
        verify(pipeline,times(2)).write(any(),anyList());
    }

    @Test
    void feedCachesArePublicButReadStateIsPrivate() {
        follows.change(2,1,true);
        follows.change(3,1,true);
        assertEquals(0,feedReads.unread(2));
        long event = feedDraft("测试缓存");
        events.publish(event,1);
        long id = jdbc.queryForObject("SELECT id FROM fc_feed WHERE event_id=?",Long.class,event);
        verifyFeedSent(id);
        feedConsumer.receive(Long.toString(id));
        long max = 9007199254740991L;
        var card = feeds.inbox(2,max,0,6).items().get(0);
        assertTrue(card.isUnread());
        assertTrue(redis.hasKey("fc:feed:detail:"+event));
        assertTrue(redis.hasKey("fc:organizer:brief:1"));
        assertEquals(1,feedReads.unread(2));
        assertTrue(redis.hasKey("fc:feed:ready:2"));
        clearInvocations(feedMapper);
        feeds.inbox(2,max,0,6);
        verify(feedMapper,never()).countInbox(2);
        verify(feedMapper,never()).details(anyList());
        verify(feedMapper,never()).organizers(anyList());
        verify(feedMapper).visible(eq(2L),anyList());
        feedReads.mark(2,List.of(id));
        feedReads.mark(2,List.of(id));
        pipeline.write(feeds.getById(id),List.of(2L));
        assertEquals(0,feedReads.unread(2));
        assertFalse(feeds.inbox(2,max,0,6).items().get(0).isUnread());
        assertTrue(feeds.inbox(3,max,0,6).items().get(0).isUnread());
        assertEquals(card.getStartsAt(),feeds.inbox(3,max,0,6).items().get(0).getStartsAt());
        assertEquals(1,feedReads.unread(3));
        events.updateIntroduction(event,1,new UpdateEventDTO("新标题","场馆","地址","活动介绍"));
        assertFalse(redis.hasKey("fc:feed:detail:"+event));
        String token = auth.login(new LoginFormDTO("13800000001","testPassword")).token();
        profiles.update(1,new ProfileDTO("新主办方","上海","简介",null,null),token);
        assertFalse(redis.hasKey("fc:organizer:brief:1"));
        var changed = feeds.inbox(3,max,0,6).items().get(0);
        assertEquals("新标题", changed.getTitle());
        assertEquals("新主办方",changed.getNickname());
        follows.change(3,1,false);
        assertEquals(0,feedReads.unread(3));
        assertTrue(feeds.inbox(3,max,0,6).items().isEmpty());
    }

    @Test
    void feedStreamRequiresUserAndDoesNotRefreshSession() throws Exception {
        String token = auth.login(new LoginFormDTO("13800000002","testPassword")).token();
        String org = auth.login(new LoginFormDTO("13800000001","testPassword")).token();
        String path = "/api/feed/stream";
        mvc.perform(get(path)).andExpect(status().isUnauthorized());
        mvc.perform(get(path).header("Authorization",org)).andExpect(status().isForbidden());
        String key = authProperties.getKeyPrefix()+"token:"+token;
        redis.expire(key,Duration.ofSeconds(80));
        var result = mvc.perform(get(path).header("Authorization","Bearer "+token))
                .andExpect(MockMvcResultMatchers.request().asyncStarted()).andReturn();
        assertTrue(result.getResponse().getContentAsString().contains("event:ready"));
        streams.changed(2,"feed");
        for (int i=0; i<100 && !result.getResponse().getContentAsString().contains("event:feed"); i++) Thread.sleep(20);
        assertTrue(result.getResponse().getContentAsString().contains("event:feed"));
        mvc.perform(get("/api/feed/unread").header("Authorization",token)).andExpect(jsonPath("$.data").value(0));
        assertTrue(redis.getExpire(key) <= 80);
        auth.logout(token);
        result.getAsyncResult(3000);
        mvc.perform(get(path).header("Authorization",token)).andExpect(status().isUnauthorized());
    }

    @Test
    void feedReadApiOnlyMarksSubmittedRowsForCurrentUser() throws Exception {
        String token = auth.login(new LoginFormDTO("13800000002","testPassword")).token();
        for (int user : List.of(2,3)) follows.change(user,1,true);
        events.publish(feedDraft("第一条"),1);
        events.publish(feedDraft("第二条"),1);
        long first = jdbc.queryForObject("SELECT MIN(feed_id) FROM fc_feed_inbox",Long.class);
        mvc.perform(post("/api/feed/read").header("Authorization",token)
                .contentType("application/json").content("["+first+"]")).andExpect(status().isOk());
        assertEquals(1,feedReads.unread(2));
        assertEquals(2,feedReads.unread(3));
        mvc.perform(post("/api/feed/read").header("Authorization",token)
                .contentType("application/json").content("[]")).andExpect(status().isBadRequest());
    }

    @Test
    void unlistHidesEventAndKeepsExistingOrders() throws Exception {
        long event = jdbc.queryForObject("SELECT event_id FROM fc_ticket_type WHERE id=?",Long.class,typeId);
        String url = "/api/organizer/events/"+event+"/unlist";
        String owner = auth.login(new LoginFormDTO("13800000001","testPassword")).token();
        String other = auth.login(new LoginFormDTO("13800000015","testPassword")).token();
        String buyer = auth.login(new LoginFormDTO("13800000002","testPassword")).token();
        mvc.perform(post(url).header("Authorization",buyer)).andExpect(status().isForbidden());
        mvc.perform(post(url).header("Authorization",other)).andExpect(status().isNotFound());
        var order = orders.book(2,request(1));
        events.detail(event,null);
        for (int i=0;i<2;i++) mvc.perform(post(url).header("Authorization",owner)).andExpect(status().isOk());
        assertEquals("OFFLINE",events.detail(event,1L).getStatus());
        assertTrue(events.browse("","",1).isEmpty());
        assertThrows(BusinessException.class, () -> events.detail(event,null));
        assertThrows(BusinessException.class, () -> orders.book(3,request(1)));
        assertEquals("PAID",orders.pay(2,order.getId()).getStatus());
        mvc.perform(post("/api/organizer/events/"+event+"/relist").header("Authorization",owner))
                .andExpect(status().isOk());
        assertEquals("PUBLISHED",events.detail(event,null).getStatus());
        assertEquals(1,jdbc.queryForObject("SELECT COUNT(*) FROM fc_feed WHERE event_id=?",Integer.class,event));
    }

    @Test
    void unlistKeepsOriginalFeedAndReadState() {
        follows.change(2,1,true);
        long event = feedDraft("下架测试");
        assertThrows(BusinessException.class, () -> events.setListed(event,1,false));
        events.publish(event,1);
        long id = jdbc.queryForObject("SELECT id FROM fc_feed WHERE event_id=?",Long.class,event);
        verifyFeedSent(id);
        feedConsumer.receive(Long.toString(id));
        assertEquals(1,feedReads.unread(2));
        events.setListed(event,1,false);
        assertEquals(0,feedReads.unread(2));
        assertTrue(feeds.inbox(2,9007199254740991L,0,6).items().isEmpty());
        events.setListed(event,1,true);
        assertEquals(1,feedReads.unread(2));
        feedReads.mark(2,List.of(id));
        events.setListed(event,1,false);
        events.setListed(event,1,true);
        assertEquals(0,feedReads.unread(2));
        assertEquals(id,feeds.inbox(2,9007199254740991L,0,6).items().get(0).getId());
    }

    @Test
    void unlistWaitsForAcceptedEarlyRequestsAndStopsNewOnes() {
        long event = jdbc.queryForObject("SELECT event_id FROM fc_ticket_type WHERE id=?",Long.class,typeId);
        jdbc.update("UPDATE fc_ticket_type SET sale_mode='SECKILL',per_user_limit=1 WHERE id=?",typeId);
        var request = early.submit(2,request(1));
        assertThrows(BusinessException.class, () -> events.setListed(event,1,false));
        earlyTx.consume(request.getId());
        events.setListed(event,1,false);
        assertThrows(BusinessException.class, () -> early.submit(3,request(1)));
        events.setListed(event,1,true);
        assertEquals("PENDING",early.submit(3,request(1)).getState());
    }

    private long feedDraft(String title) {
        var now = LocalDateTime.now(clock);
        return events.create(1, new EventFormDTO(title,"沙龙","上海","测试场馆","测试地址","活动介绍",
                now.plusHours(1),now.plusHours(3),now.minusHours(1),now.plusMinutes(30),
                List.of(new TicketTypeDTO("普通票",1000,5,2)))).getId();
    }

    @Test
    void feedDeliveryRequiresCommittedPublicationAndCurrentFollow() throws Exception {
        String user = auth.login(new LoginFormDTO("13800000002","testPassword")).token();
        String org = auth.login(new LoginFormDTO("13800000001","testPassword")).token();
        mvc.perform(get("/api/feed")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/feed").header("Authorization",org)).andExpect(status().isForbidden());
        mvc.perform(get("/api/feed?offset=-1").header("Authorization",user)).andExpect(status().isBadRequest());
        follows.change(2,1,true);
        long id = feedDraft("新活动");
        String key = "fc:feed:inbox:2";
        new TransactionTemplate(transactionManager).executeWithoutResult(tx -> {
            events.publish(id,1);
            assertFalse(redis.hasKey(key));
            tx.setRollbackOnly();
        });
        assertTrue(feeds.inbox(2,9007199254740991L,0,6).items().isEmpty());
        events.publish(id,1);
        assertThrows(BusinessException.class, () -> events.publish(id,1));
        long feedId = jdbc.queryForObject("SELECT id FROM fc_feed WHERE event_id=?",Long.class,id);
        verifyFeedSent(feedId);
        assertFalse(redis.hasKey(key));
        feedConsumer.receive(Long.toString(feedId));
        assertEquals(1L, redis.opsForZSet().zCard(key));
        mvc.perform(get("/api/feed").header("Authorization",user))
                .andExpect(jsonPath("$.data.items[0].eventId").value(id))
                .andExpect(jsonPath("$.data.items[0].nickname").value("user1"))
                .andExpect(jsonPath("$.data.hasMore").value(false));
        follows.change(3,1,true);
        assertFalse(redis.hasKey("fc:feed:inbox:3"));
        follows.change(2,1,false);
        follows.change(2,1,true);
        mvc.perform(get("/api/feed").header("Authorization",user)).andExpect(jsonPath("$.data.items.length()").value(0));
    }

    @Test
    void feedCursorAccumulatesTiesAndRepairsPartialInbox() {
        follows.change(2,1,true);
        String key = "fc:feed:inbox:2";
        for (int i=0; i<6; i++) {
            long eventId = feedDraft("动态"+i);
            events.publish(eventId,1);
            jdbc.update("UPDATE fc_feed SET published_at=? WHERE event_id=?", i<5 ? 2000L : 1000L,eventId);
        }
        redis.delete(key);
        var first = feeds.inbox(2,3000,0,2);
        assertTrue(first.hasMore());
        assertEquals(2000,first.maxTime());
        assertEquals(2,first.offset());
        events.publish(feedDraft("翻页时新发布"),1);
        redis.opsForZSet().remove(key,first.items().get(0).getId().toString());
        var second = feeds.inbox(2,first.maxTime(),first.offset(),2);
        assertEquals(7L,redis.opsForZSet().zCard(key));
        assertEquals(4,second.offset());
        var last = feeds.inbox(2,second.maxTime(),second.offset(),2);
        assertFalse(last.hasMore());
        assertEquals(1000,last.maxTime());
        assertEquals(1,last.offset());
        List<FeedItem> all = new ArrayList<>(first.items());
        all.addAll(second.items());
        all.addAll(last.items());
        assertEquals(6,all.stream().map(FeedItem::getId).distinct().count());
        assertTrue(all.stream().allMatch(item -> item.getPublishedAt() <= 2000));
    }

    private String upload(String token, String kind) throws Exception {
        var bytes = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(3,3,BufferedImage.TYPE_INT_RGB),"png",bytes);
        when(storage.read(anyString())).thenReturn(bytes.toByteArray());
        var response = mvc.perform(multipart("/api/files")
                .file(new MockMultipartFile("file","ok.png","image/png",bytes.toByteArray()))
                .param("kind",kind).header("Authorization","Bearer "+token))
                .andExpect(status().isOk()).andReturn();
        return objectMapper.readTree(response.getResponse().getContentAsByteArray()).get("data").asText();
    }

    @Test
    void avatarRequiresBindingAndOwnerBeforePublicRead() throws Exception {
        var login = auth.login(new LoginFormDTO("13800000002","testPassword"));
        String id = upload(login.token(),"avatar");
        String path = "/api/files/"+id;
        mvc.perform(get(path)).andExpect(status().isNotFound());
        mvc.perform(get(path).header("Authorization",login.token())).andExpect(status().isOk());
        String other = auth.login(new LoginFormDTO("13800000003","testPassword")).token();
        var json = objectMapper.writeValueAsString(new ProfileDTO("newname","上海","hello",id,null));
        mvc.perform(put("/api/profiles/me").contentType("application/json").content(json)
                .header("Authorization",other)).andExpect(status().isConflict());
        mvc.perform(put("/api/profiles/me").contentType("application/json").content(json)
                .header("Authorization",login.token())).andExpect(status().isOk());
        assertEquals(path,auth.authenticate(login.token()).avatar());
        mvc.perform(get(path)).andExpect(status().isOk()).andExpect(content().contentType("image/png"));
        mvc.perform(get("/api/profiles/2")).andExpect(jsonPath("$.data.phone").doesNotExist())
                .andExpect(jsonPath("$.data.nickname").value("newname"));
        mvc.perform(multipart("/api/files").file("file",new byte[]{1,2}).param("kind","avatar")
                .header("Authorization",login.token())).andExpect(status().isBadRequest());
    }

    @Test
    void draftPosterVisibleOnlyToOwnerUntilPublished() throws Exception {
        String token = auth.login(new LoginFormDTO("13800000001","testPassword")).token();
        String id = upload(token,"poster");
        var now = LocalDateTime.now(clock);
        var draft = events.create(1,new EventFormDTO("展览","展览","上海","场馆","地址","介绍",
                now.plusDays(1),now.plusDays(2),now.minusHours(1),now.plusHours(1),
                List.of(new TicketTypeDTO("入场券",100,5,1)),id));
        assertEquals("/api/files/"+id,draft.getPoster());
        mvc.perform(get(draft.getPoster())).andExpect(status().isNotFound());
        mvc.perform(get(draft.getPoster()).header("Authorization",token)).andExpect(status().isOk());
        events.publish(draft.getId(),1);
        mvc.perform(get(draft.getPoster())).andExpect(status().isOk());
    }

    @Test
    void organizerRequiresCodeAndCleanupOnlyDeletesStaleUploads() throws Exception {
        String phone="13900338888";
        var json=objectMapper.writeValueAsString(new OrganizerJoinDTO(
                new RegisterFormDTO(phone,"club","testPassword"),"123456","上海","介绍"));
        mvc.perform(post("/api/auth/organizer").contentType("application/json").content(json))
                .andExpect(status().isBadRequest());
        sessions.issueCode(phone,"localhost","123456");
        mvc.perform(post("/api/auth/organizer").contentType("application/json").content(json))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.user.role").value("ORGANIZER"));
        String token=auth.login(new LoginFormDTO(phone,"testPassword")).token();
        String id=upload(token,"cover");
        media.cleanup();
        verify(storage,never()).delete(anyString());
        jdbc.update("UPDATE fc_media SET created_at=? WHERE id=?",LocalDateTime.now(clock).minusDays(2),id);
        media.cleanup();
        verify(storage).delete(anyString());
        assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM fc_media WHERE id=?",Integer.class,id));
    }

    @Test
    void snowflakeIdsAndLegacyOrderAreCompatible() {
        var order = orders.book(2, request(2));
        assertTrue(Long.parseLong(order.getId()) > 0);
        var tickets = orders.pay(2, order.getId()).getTickets();
        assertEquals(2, tickets.size());
        assertNotEquals(tickets.get(0).getId(), tickets.get(1).getId());
        for (var ticket : tickets) {
            assertTrue(Long.parseLong(ticket.getId()) > 0);
            assertEquals(order.getId(), ticket.getOrderId());
            assertTrue(ticket.getCode().matches("[0-9a-f]{32}"));
        }
        String legacy = UUID.randomUUID().toString();
        jdbc.update("INSERT INTO fc_order (id,request_key,user_id,event_id,ticket_type_id,event_title,ticket_name,venue,starts_at,quantity,amount_cents,status,expires_at,created_at) SELECT ?,?,3,event_id,ticket_type_id,event_title,ticket_name,venue,starts_at,1,1000,'PENDING',expires_at,created_at FROM fc_order WHERE id=?", legacy, legacy, order.getId());
        assertEquals(legacy, orders.pay(3, legacy).getTickets().get(0).getOrderId());
    }

    @Test
    void independentWindowAndTimeoutClose() {
        var now = LocalDateTime.now(clock);
        var sale = new TicketTypeDTO("首发特惠", 900, 2, 1, com.fuchang.enums.SaleMode.SECKILL,
                now.plusMinutes(2), now.plusMinutes(10));
        var event = events.create(1, new EventFormDTO("早场", "沙龙", "上海", "场馆", "地址", "介绍",
                now.plusHours(2), now.plusHours(3), now.minusMinutes(5), now.plusHours(1), List.of(sale)));
        events.publish(event.getId(), 1);
        typeId = events.detail(event.getId(), null).getTickets().get(0).getId();
        assertThrows(BusinessException.class, () -> orders.book(2, request(1)));
        assertThrows(BusinessException.class, () -> early.submit(2, request(1)));
        events.updateIntroduction(event.getId(), 1, new UpdateEventDTO("早场", "场馆", "地址", "介绍",
                null, null, null, null, now.minusMinutes(1), now.plusMinutes(5)));
        assertThrows(BusinessException.class, () -> early.submit(2, request(2)));
        var application = early.submit(2, request(1));
        assertEquals(application.getId(), early.current(2, typeId).getId());
        consumer.receive(application.getId());
        var id = early.current(2, typeId).getOrderId();
        assertTrue(Long.parseLong(id) > 0);
        consumer.close(id);
        assertEquals("DONE", early.current(2, typeId).getState());
        jdbc.update("UPDATE fc_order SET expires_at=? WHERE id=?", now.minusMinutes(1), id);
        consumer.close(id);
        consumer.close(id);
        assertNull(early.current(2, typeId));
        assertNull(earlyStock.holder(typeId, 2));
        assertEquals(2, stock());
    }

    @Test
    void orphanReservationRecovery() {
        jdbc.update("UPDATE fc_ticket_type SET sale_mode='SECKILL' WHERE id=?", typeId);
        earlyStock.warm(typeId);
        String id = UUID.randomUUID().toString();
        assertEquals(0, earlyStock.reserve(typeId, 2, id));
        String key = cacheProperties.getKeyPrefix() + "seckill:unconfirmed";
        redis.opsForZSet().add(key, typeId + ":2:" + id, clock.millis() - 61000);
        dispatcher.recover();
        dispatcher.recover();
        assertNull(earlyStock.holder(typeId, 2));
        assertTrue(earlyStock.unconfirmed().isEmpty());
    }

    @Test
    void asyncEarlyRecoveryAndReplay() {
        jdbc.update("UPDATE fc_ticket_type SET name='特惠',sale_mode='SECKILL',per_user_limit=1,available_stock=2 WHERE id=?", typeId);
        var input = request(1);
        var row = early.submit(2, input);
        assertEquals("PENDING", row.getState());
        assertEquals(row.getId(), early.submit(2, input).getId());
        assertEquals(row.getId(), early.submit(2, request(1)).getId());
        assertThrows(BusinessException.class, () -> early.result(3, row.getId()));
        var other = early.submit(3, request(1));
        earlyStock.invalidate(typeId);
        assertThrows(BusinessException.class, () -> early.submit(4, request(1)));
        assertEquals(2, stock());
        earlyTx.fail(other.getId(), "test");
        earlyTx.fail(other.getId(), "test");
        earlyTx.consume(other.getId());
        assertEquals("FAILED", early.result(3, other.getId()).getState());
        var replacement = early.submit(4, request(1));
        assertThrows(BusinessException.class, () -> early.submit(5, request(1)));
        earlyTx.consume(row.getId());
        earlyTx.consume(row.getId());
        earlyTx.fail(row.getId(), "late");
        assertEquals(1, stock());
        var done = early.result(2, row.getId());
        assertEquals("DONE", done.getState());
        orders.cancel(2, done.getOrderId());
        assertEquals("CLOSED", early.result(2, row.getId()).getState());
        assertEquals(2, stock());
        var again = early.submit(2, request(1));
        for (var release : earlyRequestService.releases()) earlyStock.retryRelease(release);
        assertEquals("early_" + again.getId(), earlyStock.holder(typeId, 2));
        assertTrue(earlyRequestService.releases().isEmpty());
        earlyTx.consume(again.getId());
        earlyTx.consume(replacement.getId());
        assertEquals(0, stock());
    }

    @Test
    void lostPublishExpiresAndLateMessageCannotOrder() {
        jdbc.update("UPDATE fc_ticket_type SET name='特惠',sale_mode='SECKILL',per_user_limit=1 WHERE id=?", typeId);
        var row = early.submit(2, request(1));
        org.mockito.Mockito.verify(rabbit, org.mockito.Mockito.timeout(3000)).convertAndSend(
                org.mockito.Mockito.eq("fc.early.direct"), org.mockito.Mockito.eq("order.create"),
                org.mockito.Mockito.eq(row.getId()), org.mockito.Mockito.any(org.springframework.amqp.core.MessagePostProcessor.class),
                org.mockito.Mockito.any(org.springframework.amqp.rabbit.connection.CorrelationData.class));
        assertEquals(1, earlyRequestService.getById(row.getId()).getAttempts());
        dispatcher.dispatch();
        assertEquals(1, earlyRequestService.getById(row.getId()).getAttempts());
        jdbc.update("UPDATE fc_early_request SET next_send=? WHERE id=?", LocalDateTime.now(clock).minusSeconds(1), row.getId());
        dispatcher.dispatch();
        assertEquals(2, earlyRequestService.getById(row.getId()).getAttempts());
        jdbc.update("UPDATE fc_early_request SET created_at=?,next_send=? WHERE id=?",
                LocalDateTime.now(clock).minusMinutes(6), LocalDateTime.now(clock).minusSeconds(1), row.getId());
        dispatcher.dispatch();
        consumer.receive(row.getId());
        assertEquals("FAILED", early.result(2,row.getId()).getState());
        assertNull(earlyStock.holder(typeId, 2));
        assertEquals(5, stock());
    }

    @Test
    void asyncLastThreeAndDuplicateDeliveries() throws Exception {
        jdbc.update("UPDATE fc_ticket_type SET name='特惠',sale_mode='SECKILL',per_user_limit=1,available_stock=3 WHERE id=?", typeId);
        var pool = Executors.newFixedThreadPool(10);
        try {
            earlyStock.warm(typeId);
            var start = new CountDownLatch(1);
            List<Future<String>> jobs = new ArrayList<>();
            for (long user=2; user<=11; user++) {
                long uid = user;
                jobs.add(pool.submit(() -> {
                    start.await();
                    try { return early.submit(uid,request(1)).getId(); }
                    catch (BusinessException rejected) { return null; }
                }));
            }
            start.countDown();
            List<Future<?>> messages = new ArrayList<>();
            for (var job : jobs) {
                String id = job.get(10, TimeUnit.SECONDS);
                if (id == null) continue;
                messages.add(pool.submit(() -> earlyTx.consume(id)));
                messages.add(pool.submit(() -> earlyTx.consume(id)));
            }
            for (var job : messages) job.get(10,TimeUnit.SECONDS);
            assertEquals(6, messages.size());
            assertEquals(0, stock());
            assertEquals(3, jdbc.queryForObject("SELECT COUNT(*) FROM fc_order",Integer.class));
        } finally {
            pool.shutdownNow();
        }
    }

    private BookingDTO request(int quantity) { return new BookingDTO(typeId,quantity,UUID.randomUUID().toString()); }
    private int stock() { return jdbc.queryForObject("SELECT available_stock FROM fc_ticket_type WHERE id=?",Integer.class,typeId); }

    private long eventId() {
        return jdbc.queryForObject("SELECT event_id FROM fc_ticket_type WHERE id=?", Long.class, typeId);
    }

    private UpdateEventDTO editForm(String title) {
        return new UpdateEventDTO(title, "更新场馆", "更新地址", "更新后的活动介绍");
    }

    /** 不等待真实 120 秒，直接调整内部时间戳来验证逻辑过期分支。 */
    private void expireHot(long id, boolean hardExpired) throws Exception {
        String key = cacheProperties.getKeyPrefix() + id;
        ObjectNode json = (ObjectNode) objectMapper.readTree(redis.opsForValue().get(key));
        json.put("expireAt", clock.millis() - 1000);
        json.put("staleUntil", hardExpired ? clock.millis() - 1 : clock.millis() + 300000);
        redis.opsForValue().set(key, objectMapper.writeValueAsString(json), Duration.ofMinutes(5));
    }

    private String cachedHotTitle(long id) {
        String json = redis.opsForValue().get(cacheProperties.getKeyPrefix() + id);
        if (json == null || json.isEmpty()) return "";
        try {
            return objectMapper.readTree(json).path("data").path("title").asText();
        } catch (Exception error) {
            return "";
        }
    }

    private void awaitCondition(BooleanSupplier condition) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (!condition.getAsBoolean() && System.nanoTime() < deadline) Thread.sleep(10);
        assertTrue(condition.getAsBoolean(), "后台重建没有在测试时限内完成");
    }

    @Test
    void localLogicalExpiryTriggersBackgroundAndRefillsLocalSnapshot() throws Exception {
        long id = eventId();
        cacheProperties.setHotEventIds(List.of(id));
        cacheProperties.setLocalEnabled(true);
        var time = new AtomicLong(clock.millis());
        Clock controlledClock = mock(Clock.class);
        when(controlledClock.millis()).thenAnswer(invocation -> time.get());
        IEventCacheService cache = new EventCacheServiceImpl(redis, objectMapper, eventMapper,
                cacheProperties, redisson, rebuildExecutor, controlledClock);
        String old = cache.getDetail(id).getTitle();
        jdbc.update("UPDATE fc_event SET title='逻辑过期后台刷新后的本地快照' WHERE id=?", id);
        time.addAndGet(cacheProperties.getHotLogicalTtlSeconds() * 1000L + 1);
        assertEquals(old, cache.getDetail(id).getTitle());
        awaitCondition(() -> "逻辑过期后台刷新后的本地快照".equals(cachedHotTitle(id)));
        awaitCondition(() -> rebuildExecutor.getActiveCount() == 0);
        // 仅在测试删除 Redis 内容，证明接下来能直接使用后台更新过的本地快照。
        redis.delete(cacheProperties.getKeyPrefix() + id);
        clearInvocations(eventMapper);
        assertEquals("逻辑过期后台刷新后的本地快照", cache.getDetail(id).getTitle());
        verify(eventMapper, never()).selectDetail(id);
    }

    @Test
    void localHotCacheIsClearedAfterCommittedEdit() {
        long id = eventId();
        cacheProperties.setHotEventIds(List.of(id));
        cacheProperties.setLocalEnabled(true);
        eventCache.getDetail(id);
        clearInvocations(eventMapper);
        eventCache.getDetail(id);
        verify(eventMapper, never()).selectDetail(id);
        events.updateIntroduction(id, 1, editForm("本地缓存失效后的标题"));
        assertFalse(redis.hasKey(cacheProperties.getKeyPrefix() + id));
        assertEquals("本地缓存失效后的标题", eventCache.getDetail(id).getTitle());
        assertEquals("本地缓存失效后的标题", eventCache.getDetail(id).getTitle());
    }

    @Test
    void localHotCacheKeepsLiveTicketFieldsOutOfSharedSnapshot() {
        long id = eventId();
        cacheProperties.setHotEventIds(List.of(id));
        cacheProperties.setLocalEnabled(true);
        var first = events.detail(id, null);
        first.setTitle("请求内修改不得污染缓存");
        jdbc.update("UPDATE fc_ticket_type SET available_stock=2 WHERE id=?", typeId);
        var second = events.detail(id, null);
        assertEquals(2, second.getAvailableStock());
        assertNotEquals(first.getTitle(), second.getTitle());
        assertNull(eventCache.getDetail(id).getTickets());
        assertNull(eventCache.getDetail(id).getAvailableStock());
    }

    @Test
    void localHotCacheIsNotEvictedByRolledBackEdit() {
        long id = eventId();
        cacheProperties.setHotEventIds(List.of(id));
        cacheProperties.setLocalEnabled(true);
        String title = eventCache.getDetail(id).getTitle();
        new TransactionTemplate(transactionManager).execute(status -> {
            events.updateIntroduction(id, 1, editForm("将回滚的标题"));
            status.setRollbackOnly();
            return null;
        });
        assertEquals(title, eventCache.getDetail(id).getTitle());
        assertTrue(redis.hasKey(cacheProperties.getKeyPrefix() + id));
    }

    @Test
    void hotListingAndPrewarmOnlyIncludePublishedConfiguredEvents() throws Exception {
        long id = eventId();
        LocalDateTime now = LocalDateTime.now(clock);
        var draft = events.create(1, new EventFormDTO("精选草稿", "沙龙", "上海", "场馆", "地址", "介绍",
                now.plusDays(3), now.plusDays(3).plusHours(2), now.minusHours(1), now.plusDays(3).minusHours(1),
                List.of(new TicketTypeDTO("普通票", 100, 5, 1))));
        cacheProperties.setHotEventIds(List.of(id, draft.getId(), 987654300L));
        mvc.perform(get("/api/events/hot")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].id").value(id))
                .andExpect(jsonPath("$.data[0].hot").value(true));
        clearInvocations(eventMapper);
        eventCache.warmHotEvents();
        verify(eventMapper).selectDetail(id);
        verify(eventMapper, never()).selectDetail(draft.getId());
        String key = cacheProperties.getKeyPrefix() + id;
        var stored = objectMapper.readTree(redis.opsForValue().get(key));
        assertEquals(id, stored.path("data").path("id").asLong());
        assertTrue(stored.path("expireAt").asLong() > clock.millis());
        assertTrue(stored.path("staleUntil").asLong() > stored.path("expireAt").asLong());
        assertTrue(redis.getExpire(key) > 0);
        assertTrue(redis.getExpire(key) <= cacheProperties.getHotLogicalTtlSeconds() + cacheProperties.getHotMaxStaleSeconds());
        assertFalse(redis.hasKey(cacheProperties.getKeyPrefix() + draft.getId()));
    }

    @Test
    void endedHotEventIsNotListedOrPrewarmed() throws Exception {
        long id = eventId();
        cacheProperties.setHotEventIds(List.of(id));
        jdbc.update("UPDATE fc_event SET ends_at=? WHERE id=?", LocalDateTime.now(clock).minusHours(1), id);
        eventCache.warmHotEvents();
        assertFalse(redis.hasKey(cacheProperties.getKeyPrefix() + id));
        mvc.perform(get("/api/events/hot")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(0));
    }

    @Test
    void prewarmReplacesNegativeCacheForExistingHotEvent() throws Exception {
        long id = eventId();
        cacheProperties.setHotEventIds(List.of(id));
        redis.opsForValue().set(cacheProperties.getKeyPrefix() + id, "", Duration.ofMinutes(1));
        eventCache.warmHotEvents();
        assertEquals(id, objectMapper.readTree(redis.opsForValue().get(cacheProperties.getKeyPrefix() + id))
                .path("data").path("id").asLong());
    }

    @Test
    void logicallyExpiredHotValueReturnsWhileOneBackgroundQueryIsBlocked() throws Exception {
        long id = eventId();
        cacheProperties.setHotEventIds(List.of(id));
        String old = eventCache.getDetail(id).getTitle();
        expireHot(id, false);
        jdbc.update("UPDATE fc_event SET title='后台最新介绍' WHERE id=?", id);
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        clearInvocations(eventMapper);
        doAnswer(invocation -> {
            entered.countDown();
            if (!release.await(5, TimeUnit.SECONDS)) throw new IllegalStateException("后台等待测试超时");
            return sqlSession.selectOne("com.fuchang.mapper.EventMapper.selectDetail", Map.of("id", id));
        }).when(eventMapper).selectDetail(id);
        try {
            assertEquals(old, eventCache.getDetail(id).getTitle());
            assertTrue(entered.await(2, TimeUnit.SECONDS));
            for (int i = 0; i < 10; i++) assertEquals(old, eventCache.getDetail(id).getTitle());
            verify(eventMapper, times(1)).selectDetail(id);
            release.countDown();
            awaitCondition(() -> "后台最新介绍".equals(cachedHotTitle(id)));
        } finally {
            release.countDown();
        }
    }

    @Test
    void editingDuringBackgroundLoadPreventsOldValueFromBeingWrittenBack() throws Exception {
        long id = eventId();
        cacheProperties.setHotEventIds(List.of(id));
        eventCache.getDetail(id);
        expireHot(id, false);
        CountDownLatch snapshotRead = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        doAnswer(invocation -> {
            Object oldSnapshot = sqlSession.selectOne("com.fuchang.mapper.EventMapper.selectDetail", Map.of("id", id));
            snapshotRead.countDown();
            if (!release.await(5, TimeUnit.SECONDS)) throw new IllegalStateException("后台等待测试超时");
            return oldSnapshot;
        }).when(eventMapper).selectDetail(id);
        try {
            eventCache.getDetail(id);
            assertTrue(snapshotRead.await(2, TimeUnit.SECONDS));
            events.updateIntroduction(id, 1, new UpdateEventDTO("事务提交后的新标题", "测试场馆", "测试地址", "新介绍"));
            assertFalse(redis.hasKey(cacheProperties.getKeyPrefix() + id));
            release.countDown();
            awaitCondition(() -> rebuildExecutor.getActiveCount() == 0 && rebuildExecutor.getThreadPoolExecutor().getQueue().isEmpty());
            assertFalse(redis.hasKey(cacheProperties.getKeyPrefix() + id), "旧查询不应回填已失效缓存");
            assertEquals("事务提交后的新标题", eventCache.getDetail(id).getTitle());
            assertEquals("事务提交后的新标题", cachedHotTitle(id));
        } finally {
            release.countDown();
        }
    }

    @Test
    void hardExpiredHotValueUsesSynchronousRebuildInsteadOfUnlimitedOldData() throws Exception {
        long id = eventId();
        cacheProperties.setHotEventIds(List.of(id));
        eventCache.getDetail(id);
        expireHot(id, true);
        jdbc.update("UPDATE fc_event SET title='同步重建新标题' WHERE id=?", id);
        clearInvocations(eventMapper);
        assertEquals("同步重建新标题", eventCache.getDetail(id).getTitle());
        verify(eventMapper).selectDetail(id);
    }

    @Test
    void backgroundFailureRetainsBoundedOldValueAndLaterRequestRetries() throws Exception {
        long id = eventId();
        cacheProperties.setHotEventIds(List.of(id));
        String old = eventCache.getDetail(id).getTitle();
        expireHot(id, false);
        CountDownLatch failed = new CountDownLatch(1);
        doAnswer(invocation -> {
            failed.countDown();
            throw new IllegalStateException("模拟后台数据库故障");
        }).when(eventMapper).selectDetail(id);
        assertEquals(old, eventCache.getDetail(id).getTitle());
        assertTrue(failed.await(2, TimeUnit.SECONDS));
        awaitCondition(() -> rebuildExecutor.getActiveCount() == 0);
        assertEquals(old, cachedHotTitle(id));
        assertTrue(redis.getExpire(cacheProperties.getKeyPrefix() + id) > 0);
        jdbc.update("UPDATE fc_event SET title='故障恢复后的标题' WHERE id=?", id);
        doAnswer(invocation -> sqlSession.selectOne("com.fuchang.mapper.EventMapper.selectDetail", Map.of("id", id)))
                .when(eventMapper).selectDetail(id);
        assertEquals(old, eventCache.getDetail(id).getTitle());
        awaitCondition(() -> "故障恢复后的标题".equals(cachedHotTitle(id)));
    }

    @Test
    void fullBackgroundQueueReturnsOldValueAndAllowsSubsequentSubmission() throws Exception {
        long id = eventId();
        cacheProperties.setHotEventIds(List.of(id));
        String old = eventCache.getDetail(id).getTitle();
        expireHot(id, false);
        ThreadPoolTaskExecutor rejected = mock(ThreadPoolTaskExecutor.class);
        doThrow(new RejectedExecutionException("模拟队列已满")).when(rejected).execute(any(Runnable.class));
        IEventCacheService overloaded = new EventCacheServiceImpl(redis, objectMapper, eventMapper,
                cacheProperties, redisson, rejected, clock);
        clearInvocations(eventMapper);
        assertEquals(old, overloaded.getDetail(id).getTitle());
        assertEquals(old, overloaded.getDetail(id).getTitle());
        verify(rejected, times(2)).execute(any(Runnable.class));
        verify(eventMapper, never()).selectDetail(id);
    }

    @Test
    void hotBackgroundTaskDoesNotWaitForAnotherThreadsLock() throws Exception {
        long id = eventId();
        cacheProperties.setHotEventIds(List.of(id));
        String old = eventCache.getDetail(id).getTitle();
        expireHot(id, false);
        clearInvocations(eventMapper);
        RLock held = redisson.getLock(cacheProperties.getLockKeyPrefix() + id);
        held.lock();
        try {
            assertEquals(old, eventCache.getDetail(id).getTitle());
            // 一个栅栏任务排在提交之后，确认工作线程已处理或正在处理重建任务。
            CountDownLatch barrier = new CountDownLatch(1);
            rebuildExecutor.execute(barrier::countDown);
            assertTrue(barrier.await(2, TimeUnit.SECONDS));
            awaitCondition(() -> rebuildExecutor.getActiveCount() == 0);
            verify(eventMapper, never()).selectDetail(id);
            assertTrue(held.isHeldByCurrentThread());
        } finally {
            held.unlock();
        }
    }

    @Test
    void editingHotValueInvalidatesItBeforeLogicalExpiration() {
        long id = eventId();
        cacheProperties.setHotEventIds(List.of(id));
        eventCache.getDetail(id);
        events.updateIntroduction(id, 1, new UpdateEventDTO("未到期也要更新", "测试场馆", "测试地址", "新介绍"));
        assertFalse(redis.hasKey(cacheProperties.getKeyPrefix() + id));
        assertEquals("未到期也要更新", eventCache.getDetail(id).getTitle());
    }

    @Test
    void switchingConfiguredCacheStrategyHandlesOldJsonShape() {
        long id = eventId();
        assertNotNull(eventCache.getDetail(id));
        cacheProperties.setHotEventIds(List.of(id));
        assertNotNull(eventCache.getDetail(id));
        assertEquals("集成测试活动", cachedHotTitle(id));
        cacheProperties.setHotEventIds(List.of());
        assertNotNull(eventCache.getDetail(id));
        assertTrue(redis.opsForValue().get(cacheProperties.getKeyPrefix() + id).contains("\"title\""));
    }

    private CopyEventDTO futureSchedule() {
        LocalDateTime now = LocalDateTime.now(ZoneId.of("Asia/Shanghai")).withNano(0);
        return new CopyEventDTO("复制后的新活动", now.plusDays(2), now.plusDays(2).plusHours(2),
                now.minusHours(1), now.plusDays(2).minusHours(1));
    }

    private UpdateEventDTO timedEdit(CopyEventDTO schedule) {
        return new UpdateEventDTO("修改时间后的活动", "测试场馆", "测试地址", "新介绍", schedule.startsAt(),
                schedule.endsAt(), schedule.saleStartsAt(), schedule.saleEndsAt());
    }

    /** HTTP 请求使用无偏移的北京时间字符串，与 datetime-local 表单保持一致。 */
    @Test
    void unpublishedOrderFreeScheduleUpdateInvalidatesAndRebuildsCache() throws Exception {
        long id = eventId();
        CopyEventDTO schedule = futureSchedule();
        events.detail(id, null);
        assertTrue(events.editDetail(id, 1).isScheduleEditable());
        String token = auth.login(new LoginFormDTO("13800000001", "testPassword")).token();
        String body = objectMapper.writeValueAsString(Map.of("title", "调整后的活动", "venue", "测试场馆",
                "address", "测试地址", "description", "新介绍", "startsAt", schedule.startsAt().toString(),
                "endsAt", schedule.endsAt().toString(), "saleStartsAt", schedule.saleStartsAt().toString(),
                "saleEndsAt", schedule.saleEndsAt().toString()));
        mvc.perform(put("/api/organizer/events/{id}", id).header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk());
        assertFalse(redis.hasKey(cacheProperties.getKeyPrefix() + id));
        var updated = events.detail(id, null);
        assertEquals(schedule.startsAt(), updated.getStartsAt());
        assertEquals(schedule.endsAt(), updated.getEndsAt());
        assertEquals(schedule.saleStartsAt(), updated.getSaleStartsAt());
        assertEquals(schedule.saleEndsAt(), updated.getSaleEndsAt());
        assertEquals("PUBLISHED", updated.getStatus());
        assertTrue(redis.hasKey(cacheProperties.getKeyPrefix() + id));
    }

    @Test
    void expiredDraftCanRepairScheduleAndPublish() {
        long id = eventId();
        // setup 已发布过样例活动；还原草稿时一起移除当时无粉丝的发布记录。
        jdbc.update("DELETE FROM fc_feed WHERE event_id=?", id);
        jdbc.update("UPDATE fc_event SET status='DRAFT', ends_at=? WHERE id=?", LocalDateTime.now().minusDays(1), id);
        assertTrue(events.editDetail(id, 1).isScheduleEditable());
        events.updateIntroduction(id, 1, timedEdit(futureSchedule()));
        assertEquals("DRAFT", events.editDetail(id, 1).getStatus());
        assertFalse(redis.hasKey(cacheProperties.getKeyPrefix() + id));
        events.publish(id, 1);
        assertEquals("PUBLISHED", events.detail(id, null).getStatus());
    }

    @Test
    void everyOrderStateLocksScheduleAndSubmitRechecksAfterFormWasLoaded() {
        long id = eventId();
        assertTrue(events.editDetail(id, 1).isScheduleEditable());
        var order = orders.book(2, request(1));
        assertFalse(events.editDetail(id, 1).isScheduleEditable());
        assertEquals(409, assertThrows(BusinessException.class,
                () -> events.updateIntroduction(id, 1, timedEdit(futureSchedule()))).status());
        orders.cancel(2, order.getId());
        assertEquals(409, assertThrows(BusinessException.class,
                () -> events.updateIntroduction(id, 1, timedEdit(futureSchedule()))).status());
        var paid = orders.book(2, request(1));
        orders.pay(2, paid.getId());
        assertEquals(409, assertThrows(BusinessException.class,
                () -> events.updateIntroduction(id, 1, timedEdit(futureSchedule()))).status());
        // 只改介绍仍然允许，前端不会把禁用的时间字段重新提交。
        events.updateIntroduction(id, 1, new UpdateEventDTO("仅修改介绍", "测试场馆", "测试地址", "补充说明"));
        assertEquals("仅修改介绍", events.detail(id, null).getTitle());
    }

    @Test
    void partialAndInvalidSchedulesLeaveDatabaseAndCacheUnchanged() {
        long id = eventId();
        var before = events.detail(id, null);
        String key = cacheProperties.getKeyPrefix() + id;
        String cached = redis.opsForValue().get(key);
        var s = futureSchedule();
        List<UpdateEventDTO> invalid = List.of(
                new UpdateEventDTO("标题", "测试场馆", "测试地址", "介绍", s.startsAt(), null, null, null),
                timedEdit(new CopyEventDTO("标题", s.startsAt(), s.startsAt(), s.saleStartsAt(), s.saleEndsAt())),
                timedEdit(new CopyEventDTO("标题", s.startsAt(), s.endsAt(), s.saleEndsAt(), s.saleStartsAt())),
                timedEdit(new CopyEventDTO("标题", s.startsAt(), s.endsAt(), s.saleStartsAt(), s.startsAt().plusMinutes(1))),
                timedEdit(new CopyEventDTO("标题", LocalDateTime.now().minusDays(1), s.endsAt(), s.saleStartsAt(), s.saleEndsAt())));
        for (UpdateEventDTO form : invalid) {
            assertEquals(400, assertThrows(BusinessException.class,
                    () -> events.updateIntroduction(id, 1, form)).status());
        }
        assertEquals(before.getStartsAt(), events.editDetail(id, 1).getStartsAt());
        assertEquals(cached, redis.opsForValue().get(key));
    }

    @Test
    void rolledBackScheduleChangeKeepsOldTimeAndCache() {
        long id = eventId();
        var before = events.detail(id, null);
        String key = cacheProperties.getKeyPrefix() + id;
        String cached = redis.opsForValue().get(key);
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            events.updateIntroduction(id, 1, timedEdit(futureSchedule()));
            status.setRollbackOnly();
        });
        assertEquals(before.getStartsAt(), events.editDetail(id, 1).getStartsAt());
        assertEquals(cached, redis.opsForValue().get(key));
    }

    @Test
    void copyExpiredEventCreatesFreshDraftTicketsAndPreservesHistory() throws Exception {
        long id = eventId();
        var order = orders.book(2, request(1));
        orders.pay(2, order.getId());
        events.detail(id, null);
        String originalCache = redis.opsForValue().get(cacheProperties.getKeyPrefix() + id);
        jdbc.update("UPDATE fc_event SET ends_at=? WHERE id=?", LocalDateTime.now().minusHours(1), id);
        int ticketsBefore = jdbc.queryForObject("SELECT COUNT(*) FROM fc_ticket", Integer.class);
        int logsBefore = jdbc.queryForObject("SELECT COUNT(*) FROM fc_stock_log", Integer.class);
        var s = futureSchedule();
        String token = auth.login(new LoginFormDTO("13800000001", "testPassword")).token();
        String body = objectMapper.writeValueAsString(Map.of("title", s.title(), "startsAt", s.startsAt().toString(),
                "endsAt", s.endsAt().toString(), "saleStartsAt", s.saleStartsAt().toString(), "saleEndsAt", s.saleEndsAt().toString()));
        String response = mvc.perform(post("/api/organizer/events/{id}/copy", id)
                        .header("Authorization", "Bearer " + token).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("DRAFT"))
                .andReturn().getResponse().getContentAsString();
        long copiedId = objectMapper.readTree(response).path("data").path("id").asLong();
        assertNotEquals(id, copiedId);
        var copy = events.detail(copiedId, 1L);
        assertEquals(s.startsAt(), copy.getStartsAt());
        assertEquals(5, copy.getAvailableStock());
        assertEquals(0L, copy.getPaidOrders());
        assertNotEquals(typeId, copy.getTickets().get(0).getId());
        assertEquals(1000, copy.getTickets().get(0).getPriceCents());
        assertEquals(2, copy.getTickets().get(0).getPerUserLimit());
        assertEquals(4, stock());
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM fc_order WHERE event_id=?", Integer.class, copiedId));
        assertEquals(ticketsBefore, jdbc.queryForObject("SELECT COUNT(*) FROM fc_ticket", Integer.class));
        assertEquals(logsBefore, jdbc.queryForObject("SELECT COUNT(*) FROM fc_stock_log", Integer.class));
        assertEquals(originalCache, redis.opsForValue().get(cacheProperties.getKeyPrefix() + id));
        assertFalse(redis.hasKey(cacheProperties.getKeyPrefix() + copiedId));
        assertThrows(BusinessException.class, () -> events.detail(copiedId, null));
        events.publish(copiedId, 1);
        assertEquals("PUBLISHED", events.detail(copiedId, null).getStatus());
    }

    @Test
    void copyRequiresOwnerEndedSourceAndValidFutureSchedule() throws Exception {
        long id = eventId();
        assertEquals(409, assertThrows(BusinessException.class,
                () -> events.copyExpired(id, 1, futureSchedule())).status());
        jdbc.update("UPDATE fc_event SET ends_at=? WHERE id=?", LocalDateTime.now().minusDays(1), id);
        assertEquals(404, assertThrows(BusinessException.class,
                () -> events.copyExpired(id, 15, futureSchedule())).status());
        assertThrows(BusinessException.class, () -> events.copyExpired(id, 2, futureSchedule()));
        var s = futureSchedule();
        assertEquals(400, assertThrows(BusinessException.class,
                () -> events.copyExpired(id, 1, new CopyEventDTO("标题", s.startsAt(), s.startsAt(), s.saleStartsAt(), s.saleEndsAt()))).status());
        String body = "{}";
        String organizerToken = auth.login(new LoginFormDTO("13800000001", "testPassword")).token();
        String userToken = auth.login(new LoginFormDTO("13800000002", "testPassword")).token();
        mvc.perform(post("/api/organizer/events/{id}/copy", id).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/organizer/events/{id}/copy", id).header("Authorization", "Bearer " + userToken)
                        .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isForbidden());
        mvc.perform(post("/api/organizer/events/{id}/copy", id).header("Authorization", "Bearer " + organizerToken)
                        .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isBadRequest());
    }

    @Test
    void failedCopyRollsBackNewEventAndTicketTypes() {
        long id = eventId();
        jdbc.update("UPDATE fc_event SET ends_at=? WHERE id=?", LocalDateTime.now().minusDays(1), id);
        int eventsBefore = jdbc.queryForObject("SELECT COUNT(*) FROM fc_event", Integer.class);
        int typesBefore = jdbc.queryForObject("SELECT COUNT(*) FROM fc_ticket_type", Integer.class);
        doThrow(new IllegalStateException("模拟返回详情前失败")).when(eventMapper).selectDetail(anyLong());
        assertThrows(IllegalStateException.class, () -> events.copyExpired(id, 1, futureSchedule()));
        assertEquals(eventsBefore, jdbc.queryForObject("SELECT COUNT(*) FROM fc_event", Integer.class));
        assertEquals(typesBefore, jdbc.queryForObject("SELECT COUNT(*) FROM fc_ticket_type", Integer.class));
    }

    /** HTTP 编辑成功后缓存不存在，首次公开查询重新写入，随后命中缓存。 */
    @Test
    void editingEventCompletesInvalidateAndLazyRebuildFlow() throws Exception {
        long id = eventId();
        String key = cacheProperties.getKeyPrefix() + id;
        events.detail(id, null);
        assertTrue(redis.hasKey(key));
        String token = auth.login(new LoginFormDTO("13800000001", "testPassword")).token();
        mvc.perform(put("/api/organizer/events/{id}", id)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(editForm("编辑后活动"))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.success").value(true));
        assertFalse(redis.hasKey(key));
        assertEquals("编辑后活动", jdbc.queryForObject("SELECT title FROM fc_event WHERE id=?", String.class, id));
        assertEquals(5, stock());
        assertEquals(1000, jdbc.queryForObject("SELECT price_cents FROM fc_ticket_type WHERE id=?", Integer.class, typeId));
        clearInvocations(eventMapper);
        mvc.perform(get("/api/events/{id}", id)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.title").value("编辑后活动"))
                .andExpect(jsonPath("$.data.venue").value("更新场馆"));
        assertTrue(redis.opsForValue().get(key).contains("编辑后活动"));
        events.detail(id, null);
        verify(eventMapper, times(1)).selectDetail(id);
    }

    @Test
    void editFormReadsDatabaseInsteadOfStalePublicCache() throws Exception {
        long id = eventId();
        String key = cacheProperties.getKeyPrefix() + id;
        events.detail(id, null);
        String originalCache = redis.opsForValue().get(key);
        jdbc.update("UPDATE fc_event SET title='最新数据库内容' WHERE id=?", id);
        String token = auth.login(new LoginFormDTO("13800000001", "testPassword")).token();
        mvc.perform(get("/api/organizer/events/{id}", id).header("Authorization", "Bearer " + token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.title").value("最新数据库内容"));
        assertEquals(originalCache, redis.opsForValue().get(key));
    }

    @Test
    void editEndpointRejectsAnonymousWrongRoleAndWrongOwner() throws Exception {
        long id = eventId();
        String body = objectMapper.writeValueAsString(editForm("越权修改"));
        mvc.perform(put("/api/organizer/events/{id}", id).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isUnauthorized());
        String userToken = auth.login(new LoginFormDTO("13800000002", "testPassword")).token();
        String otherToken = auth.login(new LoginFormDTO("13800000015", "testPassword")).token();
        mvc.perform(put("/api/organizer/events/{id}", id).header("Authorization", "Bearer " + userToken)
                        .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isForbidden());
        mvc.perform(get("/api/organizer/events/{id}", id).header("Authorization", "Bearer " + userToken))
                .andExpect(status().isForbidden());
        mvc.perform(put("/api/organizer/events/{id}", id).header("Authorization", "Bearer " + otherToken)
                        .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isNotFound());
        mvc.perform(get("/api/organizer/events/{id}", id).header("Authorization", "Bearer " + otherToken))
                .andExpect(status().isNotFound());
        assertEquals("集成测试活动", jdbc.queryForObject("SELECT title FROM fc_event WHERE id=?", String.class, id));
    }

    @Test
    void invalidEditDoesNotChangeDatabaseOrInvalidateCache() throws Exception {
        long id = eventId();
        String key = cacheProperties.getKeyPrefix() + id;
        events.detail(id, null);
        String cached = redis.opsForValue().get(key);
        String token = auth.login(new LoginFormDTO("13800000001", "testPassword")).token();
        for (String title : List.of("   ", "长".repeat(101))) {
            mvc.perform(put("/api/organizer/events/{id}", id).header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(editForm(title))))
                    .andExpect(status().isBadRequest());
        }
        assertEquals(cached, redis.opsForValue().get(key));
        assertEquals("集成测试活动", jdbc.queryForObject("SELECT title FROM fc_event WHERE id=?", String.class, id));
    }

    @Test
    void rolledBackEditKeepsOriginalDatabaseAndCache() {
        long id = eventId();
        String key = cacheProperties.getKeyPrefix() + id;
        events.detail(id, null);
        String cached = redis.opsForValue().get(key);
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            events.updateIntroduction(id, 1, editForm("将回滚的修改"));
            assertEquals(cached, redis.opsForValue().get(key));
            status.setRollbackOnly();
        });
        assertEquals("集成测试活动", jdbc.queryForObject("SELECT title FROM fc_event WHERE id=?", String.class, id));
        assertEquals(cached, redis.opsForValue().get(key));
    }

    @Test
    void draftCanBeEditedWithoutPublishingOrCaching() {
        long id = eventId();
        // setup 已发布过样例活动；还原草稿时一起移除当时无粉丝的发布记录。
        jdbc.update("DELETE FROM fc_feed WHERE event_id=?", id);
        jdbc.update("UPDATE fc_event SET status='DRAFT' WHERE id=?", id);
        events.updateIntroduction(id, 1, editForm("更新草稿"));
        assertEquals("更新草稿", events.detail(id, 1L).getTitle());
        assertEquals("DRAFT", events.editDetail(id, 1).getStatus());
        assertFalse(redis.hasKey(cacheProperties.getKeyPrefix() + id));
        assertThrows(BusinessException.class, () -> events.detail(id, null));
    }

    @Test
    void activeOrdersPreventLocationChangeButAllowIntroductionAndKeepOrderSnapshot() {
        long id = eventId();
        var order = orders.book(2, request(1));
        assertEquals(409, assertThrows(BusinessException.class,
                () -> events.updateIntroduction(id, 1, editForm("更换场地"))).status());
        orders.pay(2, order.getId());
        assertEquals(409, assertThrows(BusinessException.class,
                () -> events.updateIntroduction(id, 1, editForm("更换场地"))).status());
        events.updateIntroduction(id, 1, new UpdateEventDTO("标题修订", "测试场馆", "测试地址", "补充说明"));
        assertEquals("标题修订", events.detail(id, null).getTitle());
        assertEquals("集成测试活动", orders.detail(2, order.getId()).getEventTitle());
    }

    /** 编辑等待购票的活动行锁后，应能看见其刚提交的订单，不能再改场地。 */
    @Test
    void locationEditSeesOrderCommittedWhileWaitingForEventLock() throws Exception {
        long id = eventId();
        var pool = Executors.newFixedThreadPool(2);
        CountDownLatch orderInserted = new CountDownLatch(1);
        CountDownLatch finishBooking = new CountDownLatch(1);
        CountDownLatch editReachedLock = new CountDownLatch(1);
        try {
            Future<?> booking = pool.submit(() -> new TransactionTemplate(transactionManager)
                    .executeWithoutResult(status -> {
                        orders.book(2, request(1));
                        orderInserted.countDown();
                        try {
                            if (!finishBooking.await(5, TimeUnit.SECONDS)) throw new IllegalStateException("等待提交超时");
                        } catch (InterruptedException error) {
                            Thread.currentThread().interrupt();
                            throw new IllegalStateException(error);
                        }
                    }));
            assertTrue(orderInserted.await(5, TimeUnit.SECONDS));
            // 购票已拿到锁；后续编辑进入 selectForUpdate 时记录时序，并执行真实锁定 SQL。
            doAnswer(invocation -> {
                editReachedLock.countDown();
                return sqlSession.selectOne("com.fuchang.mapper.EventMapper.selectForUpdate", Map.of("id", id));
            }).when(eventMapper).selectForUpdate(id);
            Future<Integer> editing = pool.submit(() -> assertThrows(BusinessException.class,
                    () -> events.updateIntroduction(id, 1, editForm("并发修改场地"))).status());
            assertTrue(editReachedLock.await(5, TimeUnit.SECONDS));
            finishBooking.countDown();
            booking.get(5, TimeUnit.SECONDS);
            assertEquals(409, editing.get(5, TimeUnit.SECONDS));
            assertEquals("测试场馆", jdbc.queryForObject("SELECT venue FROM fc_event WHERE id=?", String.class, id));
        } finally {
            finishBooking.countDown();
            pool.shutdownNow();
        }
    }

    @Test
    void endedOrUnsupportedStateEventCannotBeEdited() {
        long id = eventId();
        jdbc.update("UPDATE fc_event SET ends_at=? WHERE id=?", LocalDateTime.now().minusDays(1), id);
        assertEquals(409, assertThrows(BusinessException.class,
                () -> events.updateIntroduction(id, 1, editForm("历史活动"))).status());
        jdbc.update("UPDATE fc_event SET ends_at=?, status='CANCELLED' WHERE id=?", LocalDateTime.now().plusDays(1), id);
        assertEquals(409, assertThrows(BusinessException.class,
                () -> events.updateIntroduction(id, 1, editForm("取消活动"))).status());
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
                    eventMapper, cacheProperties, other, rebuildExecutor, clock);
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
                eventMapper, cacheProperties, redisson, rebuildExecutor, clock);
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
        // setup 已发布过样例活动；还原草稿时一起移除当时无粉丝的发布记录。
        jdbc.update("DELETE FROM fc_feed WHERE event_id=?", id);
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
        // setup 已发布过样例活动；还原草稿时一起移除当时无粉丝的发布记录。
        jdbc.update("DELETE FROM fc_feed WHERE event_id=?", id);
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
