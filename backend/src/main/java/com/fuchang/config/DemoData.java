package com.fuchang.config;

import com.fuchang.dto.EventFormDTO;
import com.fuchang.dto.TicketTypeDTO;
import com.fuchang.enums.SaleMode;
import com.fuchang.service.IEventService;
import com.fuchang.service.IUserService;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class DemoData implements ApplicationRunner {
    private final IUserService users;
    private final Clock clock;
    private final boolean seed;
    private final String password;
    private final IEventService events;
    public DemoData(IUserService users, Clock clock,
                    @Value("${app.seed-demo}") boolean seed,@Value("${app.demo-password}") String password, IEventService events) {
        this.users=users; this.clock=clock; this.seed=seed; this.password=password; this.events=events;
    }

    /** 启动时按开关初始化演示账号与活动；已有用户时跳过，不会每次启动重复创建。 */
    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if(!seed || users.count()>0) return;
        LocalDateTime now=LocalDateTime.now(clock);
        long organizerId=users.createAccount("13800000001", "现场发生", password, "ORGANIZER").getId();
        users.createAccount("13800000002", "周末出走计划", password, "USER");
        users.createAccount("13800000003", "另一位主办方", password, "ORGANIZER");
        String[][] samples={
            {"落日之后 · 城市独立音乐现场","音乐现场","回声 Livehouse","blue","让声音接管这个夜晚。三组独立乐队，一场关于城市与自由的现场。\n请提前到场检票，现场自由站席。"},
            {"今晚，笑着散场","脱口秀","转角小剧场","orange","把日常里的小尴尬，变成今晚的大笑声。开放麦精选演员同台，欢迎带上朋友一起松口气。"},
            {"在光的另一边","展览","白盒子艺术空间","purple","一场关于光、空间与感知的实验。沿着光线的方向，重新发现熟悉的城市。"},
            {"慢一点，城市散步会","沙龙","梧桐书店","green","从一本书聊到一条街。和有趣的人围坐，一起交换关于城市生活的新发现。"}
        };
        for(int i=0;i<samples.length;i++) {
            var sample=samples[i];
            LocalDateTime start=now.plusDays(i+2).withHour(19).withMinute(30).withSecond(0).withNano(0);
            var event=events.create(organizerId,new EventFormDTO(sample[0],sample[1],"上海",sample[2],"上海市徐汇区衡山路 "+(18+i*12)+" 号",sample[4],start,start.plusHours(2),now.minusDays(1),start.minusMinutes(30),List.of(
                    new TicketTypeDTO("早鸟票",5800+i*1000,20,1,SaleMode.SECKILL,null,null),new TicketTypeDTO("普通票",8800+i*1000,80,4))));
            events.publish(event.getId(),organizerId);
        }
        // A current session makes the complete check-in flow demonstrable immediately.
        LocalDateTime start=now.plusMinutes(30);
        var current=events.create(organizerId,new EventFormDTO("今天的现场 · 核销体验场","沙龙","上海","赴场会客厅","上海市徐汇区衡山路 8 号","用于体验购票、支付和到场核销的演示场次。核销在开场前两小时开放。",start,start.plusHours(2),now.minusDays(1),start,List.of(new TicketTypeDTO("体验票",100,30,4))));
        events.publish(current.getId(),organizerId);
    }
}
