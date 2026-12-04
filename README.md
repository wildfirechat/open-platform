# 野火开放平台
## 系统组成
野火开放平台系统包括3个部分，分别是IM系统、开放平台和应用。IM系统只是即时通讯的功能，在企业应用中需要对接大量的第三方办公类服务，比如考勤、打卡、文档、会议等，这些服务就是开放平台系统中的应用。需要一个服务来管理他们，方便他们的对接IM服务，这个服务就是开放平台。

开放平台包括3部分，[open-server](./open-server)为后端服务；[open-web](./open-web)为平台的管理平台的管理页面；[open-work](./open-work)为客户端工作平台展示的页面。

在管理后台可以创建和管理应用。每个应用都拥有一个机器人账户和一个频道，使用野火机器人SDK、频道SDK和JS SDK就可以实现应用与IM服务的交互。

客户端的工作平台页面可以展示全局应用，可以收藏普通应用，可以点击应用来打开应用。还有一种是后台应用，在前台不展示应用，但应用还是可以使用频道和机器人接口来跟IM服务交互。

开放平台与应用是一对多的关系，理论上每个应用都要有个独立的服务，我们也提供了一个demo服务野火日报服务，可以直接基于demo开发新的应用，或者参考对接方式来对接现有应用。

## 系统架构图
![架构图](http://static.wildfirechat.cn/open_arch.png)
图上红色部分为开放平台；绿色部分为应用，可能会有很多个应用，图上以应用1来举例；蓝色部分为IM系统。
### 开放平台
开放平台有后端应用和work页面组成，work页面运行在野火内置的浏览器中，内置浏览器支持JS Bridge，可以通过JS SDK来与IM SDK进行交互。
* 接口1 Work页面调用开放平台接口来登录、获取全局应用列表和用户自己的收藏应用列表、及处理收藏/取消收藏等操作。
* 接口2 Work页面通过JS SDK调用IM SDK来获取AuthCode，AuthCode用来登录开放平台使用。
* 接口3 Work页面登录时带上AuthCode，开放平台后端收到后调用野火IM进行验证AuthCode，确认前端用户身份。

### IM系统
应用页面和Work页面都会通过JS SDK来调用IM服务，最基础的调用就是获取AuthCode和config操作。

AuthCode是页面用来登录的令牌，应用页面和Work页面获取到AuthCode后去后台登录，后台再去IM服务验证用户身份，通过之后就确认了用户身份，从而完成了登录。

config是IM验证页面合法性的方法。页面去后台获取config签名，后台计算出config签名返回给页面，页面调用JS SDK的config方法，IM SDK收到签名后去IM服务验证，验证通过后，JS SDK就可以调用其它方法了。

### 应用
每个应用都是独立服务，互不影响。以App1举例，前端页面通过JS SDK与客户端的IM SDK进行交互，后端通过频道API或者机器人API来与IM服务进行交互。

### 流程图
工作页面的流程图

![流程图](http://static.wildfirechat.cn/open_flow.png)

## 编译
项目是前后端分离的，但为了方便部署，默认打包是放到一起的。编译时请先编译[open-work](./open-work)，然后编译[open-web](./open-web)，最后编译[open-server](./open-server)。默认前端页面编译后会拷贝到后端的resource目录，这样就可以前后端放到一起部署，也可以自行修改为前后端分离的方式部署。

### 前端环境与依赖
两个前端项目（[open-web](./open-web) 和 [open-work](./open-work)）都已经升级到 **Vue 3**。

* node >= 16（推荐 v18，开发验证版本 v18.19.0）
* npm >= 8（开发验证版本 v10.2.3）

主要依赖版本：

| 依赖 | 版本 | open-web | open-work |
| --- | --- | :---: | :---: |
| vue | ^3.5.13 | ✓ | ✓ |
| vue-router | ^4.5.0 | ✓ | |
| vuex | ^4.1.0 | ✓ | |
| vue-i18n | ^9.14.2 | ✓ | |
| element-plus | ^2.9.1 | ✓ | |
| @element-plus/icons-vue | ^2.3.1 | ✓ | |
| dsbridge | ^3.1.4 | | ✓ |
| axios | ^0.27.2 | ✓ | ✓ |
| @vue/cli-service | ~5.0.8 (webpack 5) | ✓ | ✓ |

其中 open-web 的 UI 库由 element-ui 换成了 [Element Plus](https://element-plus.org)（element-ui 只支持 Vue 2）。各项目更详细的说明见各自的 README。

## 启动
请参考[open-server](./open-server)说明。

## 多公司支持（应用分配）
开放平台支持按公司区分应用可见范围，用于一套 IM/开放平台服务多个公司（多租户）的场景。

### 数据来源与关系表
* **第二个数据源**：只读直连组织通讯录服务（[organization-platform](../organization-platform)）的数据库。
  公司列表取自 `t_organization`（`org_type = 0` 的公司根节点），用户所属公司取自 `t_employment`
  （`status = 0` 在职）。不经过 HTTP，组织通讯录服务短暂不可用时开放平台仍可启动。
* **关系对应表**：开放平台自己的库里新增 `t_application_company`（`application_id` + `company_id`）。

### 分配语义
* **可见性只由分配关系决定**：应用分配给哪些公司，就只有哪些公司的员工能看到；
* **未配置组织架构服务数据源**：不区分公司，所有应用所有人可见（与升级前行为一致）；
* **配置了组织架构服务数据源时**：
  * **没有分配的应用**（关系表里没有该应用的记录）→ **所有客户端都不可见**（管理后台仍能看到，需先分配公司）；
  * **新建的应用**默认没有分配 → 客户端不可见，需要先在后台分配公司；
  * **已分配的应用** → 只有分配公司的员工能在客户端工作台看到它；
* **全局应用**（管理后台勾选「全局应用」）不是「跨公司可见」的豁免，而是「**在分配到的公司范围内全员可见**」：
  它同样要分配公司（可分配多家），分配后出现在这些公司客户端的「全员」区，该公司所有员工无需手动添加即可看到；
  全局应用未分配时，与其他应用一样客户端不可见；
* 管理后台始终可以看到全部应用，并展示每个应用分配给了哪些公司，不受公司过滤影响；
* 管理后台「应用」页可以按应用设置可见公司；配置数据源后侧边栏还会出现「公司」页面，
  可以按公司维度查看、添加、移除关联应用。

### 配置
在 `open-server/config/application.properties` 中配置第二个数据源（不配置时该能力关闭，
所有应用对所有公司可见，与升级前行为一致）：

```properties
spring.org-datasource.hikari.jdbc-url=jdbc:mysql://127.0.0.1:3306/organization_server?serverTimezone=UTC&useSSL=false&allowPublicKeyRetrieval=true
spring.org-datasource.hikari.username=readonly
spring.org-datasource.hikari.password=123456
spring.org-datasource.hikari.driver-class-name=com.mysql.cj.jdbc.Driver
spring.org-datasource.hikari.read-only=true
```

建议使用只读账号，只授予组织库 `t_organization`、`t_employment` 的查询权限。该数据源
`hbm2ddl` 固定为 `none`，开放平台不会修改组织通讯录服务的表结构。

### 客户端行为
工作台（`work.html`）首次加载时通常还没登录，此时拿不到任何应用；登录成功后按当前用户所属公司
拉取一次应用列表（只包含已分配给该公司的应用）。应用详情、收藏列表同样按公司过滤。
「全局应用」会出现在这些公司的「全员」区，普通应用出现在「我的」区（用户自行添加/收藏）。

## Nginx 反向代理与 IP 白名单
默认打包部署时，open-server API、open-web 管理后台和 open-work 工作页面都跑在同一个端口（`8880`）上。如果希望对管理后台做 IP 白名单控制，推荐在前面加一层 Nginx 反向代理，通过 `allow/deny` 限制访问来源。

### 1. 绑定后端到本地（可选但推荐）
在 `open-server/config/application.properties` 中把服务绑定到 `127.0.0.1`，避免外网直接访问 8880 端口：

```properties
server.address=127.0.0.1
```

### 2. Nginx 配置示例
以下配置仅允许 `10.0.0.0/24` 和 `192.168.1.100` 访问管理后台（`/`），work 页面和 API 保持公开可访问：

```nginx
server {
    listen 80;
    server_name open.example.com;

    # 管理后台：仅允许指定 IP
    location / {
        allow 10.0.0.0/24;
        allow 192.168.1.100;
        deny all;

        proxy_pass http://127.0.0.1:8880;
        proxy_set_header Host $host;
        proxy_set_header X-Real-IP $remote_addr;
        proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for;
    }

    # work 页面：客户端工作平台，通常保持公开
    location /work.html {
        proxy_pass http://127.0.0.1:8880/work.html;
        proxy_set_header Host $host;
        proxy_set_header X-Real-IP $remote_addr;
        proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for;
    }

    # API 接口：根据业务需要决定是否加白名单
    location /api/ {
        proxy_pass http://127.0.0.1:8880/api/;
        proxy_set_header Host $host;
        proxy_set_header X-Real-IP $remote_addr;
        proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for;
    }
}
```

### 3. 验证配置
修改 Nginx 配置后重载：

```bash
nginx -t
nginx -s reload
```

注意：如果 Nginx 和 open-server 之间还有 SLB、CDN 等代理，`$remote_addr` 会是代理的地址，此时应改用 `$http_x_forwarded_for` 做限制，或在最外层代理上设置真实 IP 模块。

## 截图

应用列表
![应用列表](http://static.wildfirechat.cn/open_admin_application_list.png)

创建应用
![创建应用](http://static.wildfirechat.cn/open_admin_create_application.png)

修改应用
![修改应用](http://static.wildfirechat.cn/open_admin_modify_application.png)

手机截图

<img src="http://static.wildfirechat.cn/open_admin_client.png" width = 50% height = 50% />
