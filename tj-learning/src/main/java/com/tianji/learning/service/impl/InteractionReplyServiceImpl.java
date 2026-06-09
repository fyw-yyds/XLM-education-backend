package com.tianji.learning.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.tianji.api.client.remark.RemarkClient;
import com.tianji.api.client.user.UserClient;
import com.tianji.api.dto.user.UserDTO;
import com.tianji.common.domain.dto.PageDTO;
import com.tianji.common.exceptions.BadRequestException;
import com.tianji.common.exceptions.DbException;
import com.tianji.common.utils.BeanUtils;
import com.tianji.common.utils.CollUtils;
import com.tianji.common.utils.UserContext;
import com.tianji.learning.domain.dto.ReplyDTO;
import com.tianji.learning.domain.po.InteractionQuestion;
import com.tianji.learning.domain.po.InteractionReply;
import com.tianji.learning.domain.query.ReplyPageQuery;
import com.tianji.learning.domain.vo.ReplyVO;
import com.tianji.learning.mapper.InteractionQuestionMapper;
import com.tianji.learning.mapper.InteractionReplyMapper;
import com.tianji.learning.service.IInteractionReplyService;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.stream.Collectors;

/**
 * <p>
 * 互动问题的回答或评论 服务实现类
 * </p>
 *
 * @author auth
 * @since 2026-05-13
 */
@Service
@RequiredArgsConstructor
public class InteractionReplyServiceImpl extends ServiceImpl<InteractionReplyMapper, InteractionReply> implements IInteractionReplyService {

    private final InteractionQuestionMapper interactionQuestionMapper;
    private final UserClient userClient;
    private final RemarkClient remarkClient;

    @Override
    @Transactional
    public void addReply(ReplyDTO replyDTO) {
        //1 校验是否为空
        if (replyDTO == null){
            return;
        }
        InteractionReply reply = BeanUtils.copyBean(replyDTO, InteractionReply.class);
         reply.setUserId(UserContext.getUser());

        //2 判断是否为回答,如果可以查询到说明是评论
        boolean isAnswer = reply.getAnswerId() == null
                && reply.getTargetReplyId() == null
                && reply.getTargetUserId() == null;
        if (isAnswer){
            // 添加回答
            save(reply);
            //2.1 回答： 修改问题表最近一次回答的id，累加问题表回答次数
            interactionQuestionMapper.update(null,new LambdaUpdateWrapper<InteractionQuestion>()
                    .eq(InteractionQuestion::getId,reply.getQuestionId())
                    .setSql("answer_times = answer_times + 1")
                    .set(InteractionQuestion::getLatestAnswerId,reply.getId())
            );


        }else {
            // 2.2 是评论：保存评论
            save(reply);
            //2.2 不是，评论：累加回答下评论次数并填充属性
            lambdaUpdate()
                    .eq(InteractionReply::getId, reply.getAnswerId())
                    .setSql("reply_times = reply_times + 1")
                    .update();
        }

        // 3 如果是学生提交，标记问题状态为未查看
        if (Boolean.TRUE.equals(replyDTO.getIsStudent())) {
            interactionQuestionMapper.update(null, new LambdaUpdateWrapper<InteractionQuestion>()
                    .eq(InteractionQuestion::getId, reply.getQuestionId())
                    .set(InteractionQuestion::getStatus, 0)
            );
        }

    }

    @Override
    public PageDTO<ReplyVO> queryPageReply(ReplyPageQuery query) {
        if (query.getAnswerId() == null && query.getQuestionId() == null){
            throw new BadRequestException("问题与回答至少指定一个");
        }

        // 1 分页查询
        Page<InteractionReply> replyPage = lambdaQuery()
                .eq(query.getAnswerId() != null, InteractionReply::getAnswerId, query.getAnswerId())
                .eq(query.getQuestionId() != null, InteractionReply::getQuestionId, query.getQuestionId())
                .page(query.toMpPageDefaultSortByCreateTimeDesc());

        List<InteractionReply> replyRecords = replyPage.getRecords();
        if (CollUtils.isEmpty(replyRecords)){
            return PageDTO.empty(replyPage);
        }

        // 2 收集用户id
        Set<Long> userIds = new HashSet<>();
        Set<Long> targetUserIds = new HashSet<>();
        for (InteractionReply rr : replyRecords) {
            // 非匿名才需要查询用户信息
            if (!rr.getAnonymity()){
                userIds.add(rr.getUserId());
            }
            // 收集目标用户id（评论特有）
            if (rr.getTargetUserId() != null) {
                targetUserIds.add(rr.getTargetUserId());
            }
        }

        // 3 批量查询用户信息
        Map<Long, UserDTO> userMap = Collections.emptyMap();
        if (CollUtils.isNotEmpty(userIds)) {
            List<UserDTO> userDTOS = userClient.queryUserByIds(userIds);
            userMap = userDTOS.stream().collect(Collectors.toMap(UserDTO::getId, u -> u));
        }

        Map<Long, UserDTO> targetUserMap = Collections.emptyMap();
        if (CollUtils.isNotEmpty(targetUserIds)) {
            List<UserDTO> targetUsers = userClient.queryUserByIds(targetUserIds);
            targetUserMap = targetUsers.stream().collect(Collectors.toMap(UserDTO::getId, u -> u));
        }

        // 4 填充vo

        List<ReplyVO> voList = new ArrayList<>();
        for (InteractionReply rr : replyRecords) {
            ReplyVO vo = BeanUtils.copyBean(rr, ReplyVO.class);
            // 填充回复者信息
            if (!rr.getAnonymity()){
                UserDTO userDTO = userMap.get(rr.getUserId());
                if (userDTO != null) {
                    vo.setUserName(userDTO.getName());
                    vo.setUserIcon(userDTO.getIcon());
                }
            }
            // 填充目标用户昵称（评论特有）
            if (rr.getTargetUserId() != null) {
                UserDTO targetUser = targetUserMap.get(rr.getTargetUserId());
                if (targetUser != null) {
                    vo.setTargetUserName(targetUser.getName());
                }
            }

            // 获取点赞和评论数量


            voList.add(vo);
        }
        return PageDTO.of(replyPage, voList);
    }

    @Override
    public PageDTO<ReplyVO> adminQueryPageReply(ReplyPageQuery query) {
        if (query.getAnswerId() == null && query.getQuestionId() == null){
            throw new BadRequestException("问题与回答至少指定一个");
        }

        // 1 分页查询
        Page<InteractionReply> replyPage = lambdaQuery()
                .eq(query.getAnswerId() != null, InteractionReply::getAnswerId, query.getAnswerId())
                .eq(query.getQuestionId() != null, InteractionReply::getQuestionId, query.getQuestionId())
                .page(query.toMpPageDefaultSortByCreateTimeDesc());

        List<InteractionReply> replyRecords = replyPage.getRecords();
        if (CollUtils.isEmpty(replyRecords)){
            return PageDTO.empty(replyPage);
        }

        // 2 收集用户id
        Set<Long> userIds = new HashSet<>();
        Set<Long> targetUserIds = new HashSet<>();
        Set<Long> LikeIds = new HashSet<>();

        for (InteractionReply rr : replyRecords) {
            // 非匿名才需要查询用户信息
            if (!rr.getAnonymity()){
                userIds.add(rr.getUserId());
            }
            // 收集目标用户id（评论特有）
            if (rr.getTargetUserId() != null) {
                targetUserIds.add(rr.getTargetUserId());
            }
            LikeIds.add(rr.getId());
        }

        // 3 批量查询用户信息
        Map<Long, UserDTO> userMap = Collections.emptyMap();
        if (CollUtils.isNotEmpty(userIds)) {
            List<UserDTO> userDTOS = userClient.queryUserByIds(userIds);
            userMap = userDTOS.stream().collect(Collectors.toMap(UserDTO::getId, u -> u));
        }

        Map<Long, UserDTO> targetUserMap = Collections.emptyMap();
        if (CollUtils.isNotEmpty(targetUserIds)) {
            List<UserDTO> targetUsers = userClient.queryUserByIds(targetUserIds);
            targetUserMap = targetUsers.stream().collect(Collectors.toMap(UserDTO::getId, u -> u));
        }

        // 批量查询点赞信息
        Set<Long> bizLiked = new HashSet<>(LikeIds.size());
        if (CollUtils.isNotEmpty(LikeIds)) {
            bizLiked = remarkClient.isBizLiked(LikeIds);
            //LikeMap = bizLiked.stream().collect(Collectors.toMap(id -> id, id -> id));
        }

        // 4 填充vo
        List<ReplyVO> voList = new ArrayList<>();
        for (InteractionReply rr : replyRecords) {
            ReplyVO vo = BeanUtils.copyBean(rr, ReplyVO.class);
            // 是否被点赞
            if (bizLiked.contains(rr.getId())){
                vo.setLiked(true);
            }

            // 填充回复者信息
            if (!rr.getAnonymity()){
                UserDTO userDTO = userMap.get(rr.getUserId());
                if (userDTO != null) {
                    vo.setUserName(userDTO.getName());
                    vo.setUserIcon(userDTO.getIcon());
                }
            }
            // 填充目标用户昵称（评论特有）
            if (rr.getTargetUserId() != null) {
                UserDTO targetUser = targetUserMap.get(rr.getTargetUserId());
                if (targetUser != null) {
                    vo.setTargetUserName(targetUser.getName());
                }
            }
            voList.add(vo);
        }
        return PageDTO.of(replyPage, voList);
    }

    @Override
    public void UpdateHidden(Long id, Boolean hidden) {
            InteractionReply reply = getById(id);
            if (reply == null){
                throw new DbException("回答或评论不存在");
            }
            // 判断是否为回答是，回答下的评论也隐藏
            boolean isAnswer = reply.getAnswerId() == null
                    && reply.getTargetReplyId() == null
                    && reply.getTargetUserId() == null;
            boolean update = lambdaUpdate()
                    .eq(id != null,InteractionReply::getId, id)
                    .or()
                    .eq(isAnswer, InteractionReply::getAnswerId, id)
                    .set(InteractionReply::getHidden, hidden)
                    .update();
            if (!update){
                throw new DbException("修改失败");
            }
    }
}
