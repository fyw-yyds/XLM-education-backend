package com.example.tjremark.task;

import com.example.tjremark.service.ILikedRecordService;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
@RequiredArgsConstructor
public class likeTimesChangeTask {
    private static final List<String> BIZ_TYPES = List.of("QA","NOTE");
    private static final int MAX_BIZ_SIZE = 30;

    private  final ILikedRecordService recordService;

    @Scheduled(fixedDelay =  20000)
    public void checkedTimes(){
        for (String bizType : BIZ_TYPES) {
            recordService.readLikedTimesAndSendMessage(bizType,MAX_BIZ_SIZE);
        }
    }

}
