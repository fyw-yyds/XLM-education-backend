package com.tianji.learning.mq;

import com.tianji.learning.enums.PointsRecordType;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@AllArgsConstructor(staticName = "of")
@NoArgsConstructor
public class SignInMessage {
    Long userId;
    Integer Points;

}
