package com.tianji.learning.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.injector.methods.DeleteById;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.tianji.api.cache.CategoryCache;
import com.tianji.api.client.course.CatalogueClient;
import com.tianji.api.client.course.CategoryClient;
import com.tianji.api.client.course.CourseClient;
import com.tianji.api.client.search.SearchClient;
import com.tianji.api.client.user.UserClient;
import com.tianji.api.dto.course.CataSimpleInfoDTO;
import com.tianji.api.dto.course.CategoryBasicDTO;
import com.tianji.api.dto.course.CourseFullInfoDTO;
import com.tianji.api.dto.course.CourseSimpleInfoDTO;
import com.tianji.api.dto.user.UserDTO;
import com.tianji.common.domain.dto.PageDTO;
import com.tianji.common.exceptions.BadRequestException;
import com.tianji.common.exceptions.DbException;
import com.tianji.common.utils.*;
import com.tianji.learning.domain.dto.QuestionFormDTO;
import com.tianji.learning.domain.po.InteractionQuestion;
import com.tianji.learning.domain.po.InteractionReply;
import com.tianji.learning.domain.query.QuestionAdminPageQuery;
import com.tianji.learning.domain.query.QuestionPageQuery;
import com.tianji.learning.domain.vo.QuestionAdminVO;
import com.tianji.learning.domain.vo.QuestionVO;
import com.tianji.learning.enums.QuestionStatus;
import com.tianji.learning.mapper.InteractionQuestionMapper;
import com.tianji.learning.mapper.InteractionReplyMapper;
import com.tianji.learning.service.IInteractionQuestionService;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.SQLClientInfoException;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

/**
 * <p>
 * 互动提问的问题表 服务实现类
 * </p>
 *
 * @author auth
 * @since 2026-05-13
 */
@Service
@RequiredArgsConstructor
public class InteractionQuestionServiceImpl extends ServiceImpl<InteractionQuestionMapper, InteractionQuestion> implements IInteractionQuestionService {

    private final InteractionReplyMapper replyMapper;
    private final UserClient userClient;
    private final SearchClient searchClient;
    private final CatalogueClient catalogueClient;
    private final CategoryClient categoryClient;
    private final CourseClient courseClient;
    private final CategoryCache categoryCache;


    @Override
    public void addInteractionQuestion(QuestionFormDTO questionFormDTO) {
        //1 获取当前登录用户
        Long userId = UserContext.getUser();

        //2 封装信息到po
        InteractionQuestion interactionQuestion = BeanUtils.copyBean(questionFormDTO, InteractionQuestion.class);
        interactionQuestion.setUserId(userId);

        //3 新增到数据库
        save(interactionQuestion);
    }

    @Override
    public PageDTO<QuestionVO> queryQuestionPage(QuestionPageQuery questionPageQuery) {
        QuestionPageQuery query = questionPageQuery;
        //1 参数校验,课程id和小节id不能为空
        if (query.getCourseId() == null && query.getSectionId() == null){
            throw new BadRequestException("课程id和小节id不能为空");
        }

        //2 查询分页
        Page<InteractionQuestion> page = lambdaQuery()
                .select(InteractionQuestion.class, info -> !info.getProperty().equals("description"))
                .eq(query.getOnlyMine() != null && query.getOnlyMine() , InteractionQuestion::getUserId, UserContext.getUser())
                .eq(query.getCourseId() != null, InteractionQuestion::getCourseId, query.getCourseId())
                .eq(query.getSectionId() != null, InteractionQuestion::getSectionId, query.getSectionId())
                .eq(InteractionQuestion::getHidden, false)
                .page(query.toMpPageDefaultSortByCreateTimeDesc());
        List<InteractionQuestion> records = page.getRecords();
        // 非空校验判断
        if (CollUtils.isEmpty(records)){
            return PageDTO.empty(page);
        }

        //3 根据id查询提问者id和最新的回答的id

        //3.1 得到问题当中提问者的id和最近一次回答的id
        Set<Long> UserIds = new HashSet<>();
        Set<Long> answerIds = new HashSet<>();
        for (InteractionQuestion r : records) {
            // 当用户没有匿名时在获取用户id
            if (!r.getAnonymity()){
                UserIds.add(r.getUserId());
            }
            answerIds.add(r.getLatestAnswerId());
        }

        //3.2 根据id查询最后一次回答
        Map<Long,InteractionReply> replyMap = new HashMap<>(answerIds.size());
            //取出集合中的null值
        answerIds.remove(null);
        if (CollUtils.isNotEmpty(answerIds)){
            List<InteractionReply> list = replyMapper.selectBatchIds(answerIds);
            for (InteractionReply reply : list) {
                replyMap.put(reply.getId(),reply);
                if(!reply.getAnonymity()){
                    UserIds.add(reply.getUserId());
                }
            }
        }

        //3.3 根据提问者id查询用户信息
        UserIds.remove(null);
        Map<Long, UserDTO> userDTOMap = new HashMap<>(UserIds.size());
        if (CollUtils.isNotEmpty(UserIds)) {
            List<UserDTO> userDTOS = userClient.queryUserByIds(UserIds);
            userDTOMap = userDTOS.stream().collect(Collectors.toMap(
                    UserDTO::getId, u -> u
            ));
        }

        // 4 封装vo
        List<QuestionVO> questionVOS = new ArrayList<>(records.size());
        for (InteractionQuestion record : records) {
            //4.1 将po转换为vo
            QuestionVO questionVO = BeanUtils.copyBean(record, QuestionVO.class);
            questionVO.setUserId(null);
            //4.2 将提问者填入到vo
            if (!record.getAnonymity()){
                UserDTO userDTO = userDTOMap.get(record.getUserId());
                if (userDTO != null){
                    questionVO.setUserId(userDTO.getId());
                    questionVO.setUserIcon(userDTO.getIcon());
                    questionVO.setUserName(userDTO.getName());
                }
            }

            //4.3 封装最近一次回答问题的信息
            InteractionReply reply = replyMap.get(record.getLatestAnswerId());
            if (reply != null){
                questionVO.setLatestReplyContent(reply.getContent());
                if (!reply.getAnonymity()){
                    UserDTO userDTO = userDTOMap.get(record.getUserId());
                    if (userDTO!= null) {
                        questionVO.setLatestReplyUser(userDTO.getName());
                    }
                }
            }

            questionVOS.add(questionVO);
        }


        return PageDTO.of(page,questionVOS);
    }

    @Override
    public QuestionVO queryQuestionById(Long id) {
        //1 根据id获取数据
        InteractionQuestion interactionQuestion = getById(id);

        //2 数据校验
        if (interactionQuestion == null || interactionQuestion.getHidden()){
            // 如果数据为null或者被隐藏返回null
            return null;
        }

        //3 获取提问者的信息
        UserDTO userDTO = null;
        if (!interactionQuestion.getAnonymity()){
            userDTO = userClient.queryUserById(interactionQuestion.getUserId());
        }

        //4 将po封装为vo
        QuestionVO vo = BeanUtils.copyBean(interactionQuestion, QuestionVO.class);
        if (userDTO != null){
            vo.setUserIcon(userDTO.getIcon());
            vo.setUserName(userDTO.getName());
        }
        return vo;
    }

    @Override
    public PageDTO<QuestionAdminVO> queryQuestionPageAdmin(QuestionAdminPageQuery query) {
        //1 获取课程id
        List<Long> coursesIds = null;
        if (StringUtils.isNotBlank(query.getCourseName())){
            coursesIds = searchClient.queryCoursesIdByName(query.getCourseName());
            if (CollUtils.isEmpty(coursesIds)){
                return PageDTO.empty(0L,0L);
            }
        }

        //2 分页查询
        Integer status = query.getStatus();
        LocalDateTime beginTime = query.getBeginTime();
        LocalDateTime endTime = query.getEndTime();
        Page<InteractionQuestion> page = lambdaQuery()
                .in(coursesIds != null, InteractionQuestion::getCourseId, coursesIds)
                .eq(status != null, InteractionQuestion::getStatus, status)
                .gt(beginTime != null, InteractionQuestion::getCreateTime, beginTime)
                .lt(endTime != null, InteractionQuestion::getCreateTime, endTime)
                .page(query.toMpPageDefaultSortByCreateTimeDesc());
        List<InteractionQuestion> records = page.getRecords();
        if (ObjectUtils.isEmpty(records)){
            return PageDTO.empty(page);
        }

        //3 获取 vo 需要的数据： 用户、 课程数据 、 章节数据
        Set<Long> userIds = new HashSet<>();
        Set<Long> cIds = new HashSet<>();
        Set<Long> CateIds = new HashSet<>();
        for (InteractionQuestion r : records) {
            userIds.add(r.getUserId());
            cIds.add(r.getCourseId());
            CateIds.add(r.getSectionId());
            CateIds.add(r.getChapterId());
        }
        //3.1 用户信息
        Map<Long, UserDTO> uMap = new HashMap<>(userIds.size());
        List<UserDTO> userDTOS = userClient.queryUserByIds(userIds);
        if (CollUtils.isNotEmpty(userDTOS)){
             uMap = userDTOS.stream().collect(Collectors.toMap(UserDTO::getId, u -> u));
        }

        //3.2 课程数据
        List<CourseSimpleInfoDTO> courseDtos = courseClient.getSimpleInfoList(cIds);
        Map<Long, CourseSimpleInfoDTO> cMap = new HashMap<>(cIds.size());
        if (CollUtils.isNotEmpty(courseDtos)){
            cMap  = courseDtos.stream().collect(Collectors.toMap(CourseSimpleInfoDTO::getId, c -> c));
        }

        //3.3 章节数据
        Map<Long, String> cataMap = new HashMap<>(CateIds.size());
        List<CataSimpleInfoDTO> CataList = catalogueClient.batchQueryCatalogue(CateIds);
        if (CollUtils.isNotEmpty(CataList)){
            cataMap = CataList.stream().collect(Collectors.toMap(CataSimpleInfoDTO::getId, CataSimpleInfoDTO::getName));
        }

        //4 封装vo
        List<QuestionAdminVO>  vos = new ArrayList<>();
        //4.1 将po转换为vo
        for (InteractionQuestion r : records) {
            QuestionAdminVO vo = BeanUtils.copyBean(r, QuestionAdminVO.class);
            vos.add(vo);
            //4.2 填充用户信息
            UserDTO userDTO = uMap.get(r.getUserId());
            if (userDTO != null){
                vo.setUserName(userDTO.getName());
                vo.setUserIcon(userDTO.getIcon());
            }

            //4.3 填充课程信息
            CourseSimpleInfoDTO courseSimpleInfoDTO = cMap.get(r.getCourseId());
            if (courseSimpleInfoDTO != null){
                vo.setCourseName(courseSimpleInfoDTO.getName());
                vo.setCategoryName(categoryCache.getCategoryNames(courseSimpleInfoDTO.getCategoryIds()));
            }

            //4.4 填充章节信息以及分类信息
            vo.setSectionName(cataMap.getOrDefault(r.getSectionId(),""));
            vo.setChapterName(cataMap.getOrDefault(r.getChapterId(),""));
        }

        return PageDTO.of(page,vos);
    }

    @Override
    public QuestionAdminVO queryQuestionByIdAdmin(Long id) {
        //1 根据id查询po
        InteractionQuestion question = getById(id);
        if (question == null){
            return null;
        }
        QuestionAdminVO vo = BeanUtils.copyBean(question, QuestionAdminVO.class);

        //2 提问者的信息
        UserDTO userDTO = userClient.queryUserById(question.getUserId());
        if (userDTO != null){
            vo.setUserIcon(userDTO.getIcon());
            vo.setUserName(userDTO.getName());
        }

        //3 课程三级分类,课程名称,课程负责老师
        CourseFullInfoDTO courseFullInfoDTO = courseClient.getCourseInfoById(question.getCourseId(), false, true);
        if (courseFullInfoDTO != null){
            vo.setCategoryName(categoryCache.getCategoryNames(courseFullInfoDTO.getCategoryIds()));
            vo.setCourseName(courseFullInfoDTO.getName());
            List<Long> teacherIds = courseFullInfoDTO.getTeacherIds();
            List<UserDTO> techerList = userClient.queryUserByIds(teacherIds);
            String techerName = techerList.stream().map(UserDTO::getName).collect(Collectors.joining(","));
            vo.setTeacherName(techerName);
        }
        //6 课程所属章节


        //7 将状态修改为以查看
        boolean update = lambdaUpdate()
                .eq(id != null, InteractionQuestion::getId, id)
                .set(InteractionQuestion::getStatus, QuestionStatus.CHECKED)
                .update();

        return vo;
    }

    @Transactional
    @Override
    public void InteractionQuestionDelete(long id) {
        //1 查询问题是存在
        InteractionQuestion question = getById(id);
        if (question == null){
            return;
        }

        //2 判断是否为当前用户提问，不是则报错
        Long userId = UserContext.getUser();
        if (!question.getUserId().equals(userId)){
            throw new RuntimeException("不能删除非本人的问题");
        }

        //3 删除问题及问题下单回答及评论
        boolean remove = lambdaUpdate()
                .eq(InteractionQuestion::getId, id)
                .remove();
        if (!remove){
            throw new RuntimeException("删除问题失败");
        }

        int delete = replyMapper.delete(
                new LambdaQueryWrapper<InteractionReply>()
                        .eq(InteractionReply::getQuestionId, id)
        );
    }

    @Override
    public void updateInteractionQuestion(Long id, QuestionFormDTO questionFormDTO) {
        // 1. 查询问题是否存在
        InteractionQuestion question = getById(id);
        if (question == null) {
            throw new BadRequestException("问题不存在");
        }

        // 2. 判断是否为当前用户提问，不是则无权修改
        Long userId = UserContext.getUser();
        if (!question.getUserId().equals(userId)) {
            throw new BadRequestException("只能修改自己提出的问题");
        }

        // 3. 更新问题（只更新标题、描述、是否匿名）
        boolean update = lambdaUpdate()
                .eq(InteractionQuestion::getId, id)
                .set(InteractionQuestion::getTitle, questionFormDTO.getTitle())
                .set(InteractionQuestion::getDescription, questionFormDTO.getDescription())
                .set(InteractionQuestion::getAnonymity, questionFormDTO.getAnonymity())
                .update();
        if (!update){
            throw new DbException("修改失败");
        }
    }

    @Override
    public void updateHiddenQuestionPageAdmin(Long id, Boolean hidden) {
        // 1. 查询问题是否存在
        InteractionQuestion question = getById(id);
        if (question == null) {
            throw new BadRequestException("问题不存在");
        }

        //2 修改hidden状态
        boolean update = lambdaUpdate()
                .eq(InteractionQuestion::getId, id)
                .set(InteractionQuestion::getHidden, hidden)
                .update();
        if (!update){
            throw new DbException("修改失败");
        }
    }
}
