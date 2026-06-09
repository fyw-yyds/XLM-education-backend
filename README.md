# 天机学堂 · 在线教育平台后端

基于 Spring Cloud Alibaba 微服务架构的大型在线教育平台后端。

## 项目架构

```
客户端（浏览器/APP）
        │
        ▼
  ┌─────────────┐
  │  Gateway    │  网关（路由鉴权、负载均衡）
  │  (tj-gateway)│
  └──────┬──────┘
         │
         ▼
  ┌─────────────┐     ┌─────────────┐
  │  Nacos      │     │  XXL-JOB   │
  │  (注册配置中心)│     │  (分布式调度) │
  └─────────────┘     └─────────────┘
         │
         ├──────────────────────────┐
         │                          │
  ┌──────▼──────┐          ┌───────▼──────┐
  │  业务微服务   │          │  公共模块    │
  │  tj-user    │          │  tj-common  │
  │  tj-course  │          │  tj-api     │
  │  tj-learning│          └──────────────┘
  │  tj-media   │
  │  tj-trade   │     ┌──────────────┐
  │  tj-pay     │     │  中间件      │
  │  tj-promotion│     │  Redis      │（虚拟机部署）
  │  tj-remark  │     │  MySQL      │（虚拟机部署）
  │  tj-exam    │     │  RabbitMQ   │（虚拟机部署）
  │  tj-search  │     │  Elasticsearch│（虚拟机部署）
  │  tj-auth    │     └──────────────┘
  │  tj-data    │
  │  tj-message │
  └─────────────┘
```

## 技术栈

| 类别 | 技术 |
|------|------|
| 微服务框架 | Spring Cloud Alibaba |
| 注册/配置中心 | Nacos |
| 网关 | Spring Cloud Gateway |
| ORM | MyBatis-Plus |
| 缓存 | Redis |
| 数据库 | MySQL |
| 消息队列 | RabbitMQ |
| 分布式调度 | XXL-JOB |
| 搜索引擎 | Elasticsearch |
| 对象存储 | MinIO |

## 部署架构说明

- **中间件（MySQL / Redis / RabbitMQ / Nacos / MinIO）**：部署在 Linux 虚拟机上
- **微服务应用**：运行在本地开发环境，通过内网连接虚拟机上的中间件
- **前端页面**：部署在虚拟机 Nginx 上

## 模块说明

| 模块 | 功能 |
|------|------|
| tj-gateway | 网关服务，统一路由与鉴权 |
| tj-auth | 认证授权服务 |
| tj-user | 用户服务 |
| tj-course | 课程服务 |
| tj-learning | 学习中心（学习计划、进度追踪） |
| tj-media | 媒资服务（视频处理） |
| tj-trade | 交易服务 |
| tj-pay | 支付服务 |
| tj-promotion | 促销服务（优惠券） |
| tj-remark | 评价互动服务（点赞、评论） |
| tj-exam | 考试服务 |
| tj-search | 搜索服务 |
| tj-data | 数据中心 |
| tj-message | 消息服务 |
| tj-common | 公共依赖模块 |
| tj-api | API 接口模块 |

## 快速启动

```bash
# 1. 确保虚拟机上的中间件已启动（Nacos / MySQL / Redis / RabbitMQ）

# 2. 构建项目
mvn clean install -DskipTests

# 3. 启动网关
java -jar tj-gateway/target/tj-gateway.jar

# 4. 依次启动各微服务（按依赖顺序）
java -jar tj-auth/target/tj-auth.jar
java -jar tj-user/target/tj-user.jar
# ... 其他服务
```
