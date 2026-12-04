package cn.wildfirechat.app;


import cn.wildfirechat.app.jpa.*;
import cn.wildfirechat.app.org.jpa.OrgCompanyEntity;
import cn.wildfirechat.app.pojo.*;
import cn.wildfirechat.app.service.ApplicationVisibilityService;
import cn.wildfirechat.app.service.CompanyService;
import cn.wildfirechat.app.shiro.AuthCodeToken;
import cn.wildfirechat.app.tools.RateLimiter;
import cn.wildfirechat.common.ErrorCode;
import cn.wildfirechat.pojos.*;
import cn.wildfirechat.proto.ProtoConstants;
import cn.wildfirechat.sdk.*;
import cn.wildfirechat.sdk.model.IMResult;
import com.aliyun.oss.ClientException;
import com.aliyun.oss.OSS;
import com.aliyun.oss.OSSClientBuilder;
import com.aliyun.oss.OSSException;
import com.aliyun.oss.model.PutObjectRequest;
import com.google.gson.Gson;
import com.qcloud.cos.COSClient;
import com.qcloud.cos.ClientConfig;
import com.qcloud.cos.auth.BasicCOSCredentials;
import com.qcloud.cos.auth.COSCredentials;
import com.qcloud.cos.exception.CosClientException;
import com.qcloud.cos.http.HttpProtocol;
import com.qiniu.common.QiniuException;
import com.qiniu.http.Response;
import com.qiniu.storage.Configuration;
import com.qiniu.storage.Region;
import com.qiniu.storage.UploadManager;
import com.qiniu.storage.model.DefaultPutRet;
import com.qiniu.util.Auth;
import io.minio.MinioClient;
import io.minio.PutObjectArgs;
import io.minio.errors.MinioException;
import org.apache.commons.codec.binary.Base64;
import org.apache.commons.codec.digest.DigestUtils;
import org.apache.shiro.SecurityUtils;
import org.apache.shiro.authc.*;
import org.apache.shiro.subject.Subject;
import org.h2.util.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.web.multipart.MultipartFile;

import javax.annotation.PostConstruct;
import javax.servlet.http.HttpServletResponse;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.MalformedURLException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.InvalidKeyException;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static cn.wildfirechat.app.RestResult.RestCode.*;
import static cn.wildfirechat.proto.ProtoConstants.ChannelState.*;

@org.springframework.stereotype.Service
public class ServiceImpl implements Service {
    private static final Logger LOG = LoggerFactory.getLogger(ServiceImpl.class);

    //允许上传的图片扩展名，不包含 svg（svg 里可以嵌脚本）
    private static final Set<String> IMAGE_SUFFIXES = new HashSet<>(Arrays.asList(".jpg", ".jpeg", ".png", ".gif", ".webp"));

    //data.sql 里预置的管理员默认密码，启动时检查是否还在使用
    private static final String DEFAULT_ADMIN_PASSWORD = "admin123";

    @Value("${im.admin_url}")
    private String mAdminUrl;

    @Value("${im.admin_secret}")
    private String mAdminSecret;

    @Value("${media.server.media_type}")
    private int ossType;

    @Value("${media.server_url}")
    private String ossUrl;

    @Value("${media.access_key}")
    private String ossAccessKey;

    @Value("${media.secret_key}")
    private String ossSecretKey;

    @Value("${media.bucket_name}")
    private String ossBucket;
    @Value("${media.bucket_domain}")
    private String ossBucketDomain;

    @Autowired
    private ApplicationEntityRepository applicationEntityRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private UserApplicationRepository userApplicationRepository;

    @Autowired
    private ApplicationCompanyRepository applicationCompanyRepository;

    @Autowired
    private CompanyService companyService;

    @Autowired
    private ApplicationVisibilityService applicationVisibilityService;

    private RateLimiter rateLimiter;

    @PostConstruct
    private void init() {
        AdminConfig.initAdmin(mAdminUrl, mAdminSecret);
        rateLimiter = new RateLimiter(60, 200);
    }

    //默认密码写在文档里是公开的，没改等于管理后台没有密码，启动时检查并告警
    @EventListener(ApplicationReadyEvent.class)
    public void checkDefaultPassword() {
        userRepository.findAll().forEach(user -> {
            String md5 = new Base64().encodeToString(DigestUtils.getDigest("MD5").digest((DEFAULT_ADMIN_PASSWORD + user.getSalt()).getBytes(StandardCharsets.UTF_8)));
            if (md5.equals(user.getPasswordMd5())) {
                LOG.warn("*****************************************************************");
                LOG.warn("账户 {} 仍在使用默认密码，请立即登录管理后台修改密码！", user.getAccount());
                LOG.warn("*****************************************************************");
            }
        });
    }

    public RestResult login(HttpServletResponse httpResponse, String account, String password) {
        Subject subject = SecurityUtils.getSubject();
        UsernamePasswordToken token = new UsernamePasswordToken(account, password);

        try {
            subject.login(token);
        } catch (UnknownAccountException uae) {
            return RestResult.error(ERROR_CODE_ACCOUNT_NOT_EXIST);
        } catch (IncorrectCredentialsException ice) {
            return RestResult.error(RestResult.RestCode.ERROR_CODE_PASSWORD_INCORRECT);
        } catch (LockedAccountException lae) {
            return RestResult.error(RestResult.RestCode.ERROR_CODE_PASSWORD_INCORRECT);
        } catch (ExcessiveAttemptsException eae) {
            return RestResult.error(RestResult.RestCode.ERROR_CODE_PASSWORD_INCORRECT);
        } catch (AuthenticationException ae) {
            return RestResult.error(RestResult.RestCode.ERROR_CODE_PASSWORD_INCORRECT);
        }

        if (subject.isAuthenticated()) {
            long timeout = subject.getSession().getTimeout();
            LOG.info("Login success " + timeout);
        } else {
            token.clear();
            return RestResult.error(RestResult.RestCode.ERROR_CODE_PASSWORD_INCORRECT);
        }

        Object sessionId = subject.getSession().getId();
        httpResponse.setHeader("authToken", sessionId.toString());

        return RestResult.ok(null);
    }

    @Override
    public RestResult clientLogin(HttpServletResponse httpResponse, String appId, int appType, String authcode) {
        Subject subject = SecurityUtils.getSubject();
        AuthCodeToken token = new AuthCodeToken(appId, appType, authcode);

        try {
            subject.login(token);
        } catch (UnknownAccountException uae) {
            return RestResult.error(ERROR_CODE_ACCOUNT_NOT_EXIST);
        } catch (IncorrectCredentialsException ice) {
            return RestResult.error(RestResult.RestCode.ERROR_CODE_PASSWORD_INCORRECT);
        } catch (LockedAccountException lae) {
            return RestResult.error(RestResult.RestCode.ERROR_CODE_PASSWORD_INCORRECT);
        } catch (ExcessiveAttemptsException eae) {
            return RestResult.error(RestResult.RestCode.ERROR_CODE_PASSWORD_INCORRECT);
        } catch (AuthenticationException ae) {
            return RestResult.error(RestResult.RestCode.ERROR_CODE_PASSWORD_INCORRECT);
        }

        if (subject.isAuthenticated()) {
            long timeout = subject.getSession().getTimeout();
            LOG.info("Login success " + timeout);
        } else {
            return RestResult.error(RestResult.RestCode.ERROR_CODE_PASSWORD_INCORRECT);
        }

        Object sessionId = subject.getSession().getId();
        httpResponse.setHeader("authToken", sessionId.toString());

        return RestResult.ok(null);
    }

    @Override
    public RestResult updatePassword(String oldPassword, String newPassword) {
        Subject subject = SecurityUtils.getSubject();
        if (!subject.isAuthenticated()) {
            return RestResult.error(ERROR_NOT_LOGIN);
        }
        String account = (String) subject.getPrincipal();
        Optional<User> optionalUser = userRepository.findByAccount(account);
        if (!optionalUser.isPresent()) {
            return RestResult.error(ERROR_CODE_ACCOUNT_NOT_EXIST);
        }

        User user = optionalUser.get();
        String md5 = new Base64().encodeToString(DigestUtils.getDigest("MD5").digest((oldPassword + user.getSalt()).getBytes(StandardCharsets.UTF_8)));
        if (!md5.equals(user.getPasswordMd5())) {
            return RestResult.error(ERROR_CODE_PASSWORD_INCORRECT);
        }

        String newMd5 = new Base64().encodeToString(DigestUtils.getDigest("MD5").digest((newPassword + user.getSalt()).getBytes(StandardCharsets.UTF_8)));
        user.setPasswordMd5(newMd5);
        userRepository.save(user);

        return RestResult.ok(null);
    }

    public String getUserId() {
        Subject subject = SecurityUtils.getSubject();
        if (subject.isAuthenticated()) {
            return (String) subject.getPrincipal();
        }
        return null;
    }

    @Override
    public RestResult getAccount() {
        Subject subject = SecurityUtils.getSubject();
        if (subject.isAuthenticated()) {
            IMResult<InputOutputUserInfo> userInfoIMResult = null;
            try {
                userInfoIMResult = UserAdmin.getUserByUserId((String) (subject.getPrincipal()));
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
            if (userInfoIMResult == null) {
                LOG.error("getAccount error {}, UserAdmin.getUserByUserId return null", subject.getPrincipal());
            } else {
                if (userInfoIMResult.code == 0) {
                    OutputApplicationUserInfo outputApplicationUserInfo = new OutputApplicationUserInfo();
                    InputOutputUserInfo userInfo = userInfoIMResult.getResult();
                    outputApplicationUserInfo.setUserId(userInfo.getUserId());
                    outputApplicationUserInfo.setDisplayName(userInfo.getDisplayName());
                    outputApplicationUserInfo.setPortraitUrl(userInfo.getPortrait());
                    return RestResult.ok(outputApplicationUserInfo);
                } else {
                    LOG.error("getAccount error {}, {}", userInfoIMResult.code, userInfoIMResult.msg);
                }
            }
        }
        return RestResult.error(ERROR_NOT_EXIST);
    }

    @Override
    public RestResult createApplication(PojoApplicationEntity pojoApplicationEntity) throws Exception {
        if (StringUtils.isNullOrEmpty(pojoApplicationEntity.targetId)) {
            pojoApplicationEntity.targetId = UUID.randomUUID().toString();
        }
        if (applicationEntityRepository.findByTargetId(pojoApplicationEntity.targetId).isPresent()) {
            return RestResult.error(ERROR_CODE_APPLICATION_ALREADY_EXIST);
        }
        //save application entry;
        if (StringUtils.isNullOrEmpty(pojoApplicationEntity.secret)) {
            pojoApplicationEntity.secret = UUID.randomUUID().toString();
        }
        pojoApplicationEntity.createDt = System.currentTimeMillis();
        pojoApplicationEntity.updateDt = pojoApplicationEntity.createDt;

        ApplicationEntity entity = convertApplicationPojo(pojoApplicationEntity);
        applicationEntityRepository.save(entity);

        if (entity.getType() == 0) {
            createRobotByApplicationEntity(entity);
            createChannelByApplicationEntity(entity);
        } else if (entity.getType() == 1) {
            createChannelByApplicationEntity(entity);
        } else if (entity.getType() == 2) {
            createRobotByApplicationEntity(entity);
        } else if (entity.getType() == 3) {
            // web application only, no channel or robot
        } else {
            return RestResult.error(ERROR_CODE_APPLICATION_TYPE_INVALID);
        }
        return RestResult.ok(pojoApplicationEntity);
    }

    private void createRobotByApplicationEntity(ApplicationEntity entity) throws Exception {
        InputCreateRobot inputCreateRobot = new InputCreateRobot();
        inputCreateRobot.setUserId(entity.getTargetId());
        inputCreateRobot.setName(entity.getTargetId());
        inputCreateRobot.setDisplayName(entity.getName());
        inputCreateRobot.setPortrait(entity.getPortraitUrl());
        inputCreateRobot.setOwner("admin");
        inputCreateRobot.setSecret(entity.getSecret());
        inputCreateRobot.setCallback(entity.getServerUrl());
        IMResult<OutputCreateRobot> outputCreateRobotIMResult = UserAdmin.createRobot(inputCreateRobot);
        if (outputCreateRobotIMResult.getErrorCode() != ErrorCode.ERROR_CODE_SUCCESS) {
            throw new Exception("create robot failure");
        }
    }

    private void createChannelByApplicationEntity(ApplicationEntity entity) throws Exception {
        InputCreateChannel inputCreateChannel = new InputCreateChannel();
        inputCreateChannel.setTargetId(entity.getTargetId());
        inputCreateChannel.setOwner(entity.getTargetId());
        inputCreateChannel.setName(entity.getName());
        inputCreateChannel.setPortrait(entity.getPortraitUrl());
        if (!StringUtils.isNullOrEmpty(entity.getServerUrl())) {
            inputCreateChannel.setCallback(entity.getServerUrl() + "/" + entity.getTargetId());
        }
        inputCreateChannel.setAuto(1);
        inputCreateChannel.setSecret(entity.getSecret());
        inputCreateChannel.setDesc(entity.getDescription());
        if (entity.getType() == 0) {
            inputCreateChannel.setState(Channel_State_Mask_Active_Subscribe | Channel_State_Mask_FullInfo | Channel_State_Mask_Message_Unsubscribed | Channel_State_Mask_Unsubscribed_User_Access | Channel_State_Mask_Private);
        } else {
            if (entity.isGlobal()) {
                inputCreateChannel.setState(Channel_State_Mask_Active_Subscribe | Channel_State_Mask_FullInfo | Channel_State_Mask_Message_Unsubscribed | Channel_State_Mask_Unsubscribed_User_Access | Channel_State_Mask_Global);
            } else {
                inputCreateChannel.setState(Channel_State_Mask_Active_Subscribe | Channel_State_Mask_FullInfo | Channel_State_Mask_Unsubscribed_User_Access);
            }
        }
        IMResult<OutputCreateChannel> outputCreateChannelIMResult = GeneralAdmin.createChannel(inputCreateChannel);
        if (outputCreateChannelIMResult.getErrorCode() != ErrorCode.ERROR_CODE_SUCCESS) {
            throw new Exception("create channel failure");
        }
    }

    @Override
    public RestResult updateApplication(PojoApplicationEntity pojoApplicationEntity) throws Exception {
        if (StringUtils.isNullOrEmpty(pojoApplicationEntity.targetId)) {
            return RestResult.error(ERROR_INVALID_PARAMETER);
        }

        Optional<ApplicationEntity> optionalApplicationEntity = applicationEntityRepository.findByTargetId(pojoApplicationEntity.targetId);
        if (!optionalApplicationEntity.isPresent()) {
            return RestResult.error(ERROR_NOT_EXIST);
        }

        //save application entry;
        if (StringUtils.isNullOrEmpty(pojoApplicationEntity.secret)) {
            pojoApplicationEntity.secret = UUID.randomUUID().toString();
        }
        pojoApplicationEntity.updateDt = System.currentTimeMillis();

        if (pojoApplicationEntity.createDt == 0) {
            pojoApplicationEntity.createDt = optionalApplicationEntity.get().getCreateDt();
        }


        ApplicationEntity entity = convertApplicationPojo(pojoApplicationEntity);
        applicationEntityRepository.save(entity);

        if (entity.getType() == 0) {
            createRobotByApplicationEntity(entity);
            createChannelByApplicationEntity(entity);
        } else if (entity.getType() == 1) {
            createChannelByApplicationEntity(entity);
        } else if (entity.getType() == 2) {
            createRobotByApplicationEntity(entity);
        }

        return RestResult.ok(pojoApplicationEntity);
    }

    @Override
    public RestResult deleteApplication(String targetId) throws Exception {
        Optional<ApplicationEntity> optionalApplicationEntity = applicationEntityRepository.findByTargetId(targetId);
        if (!optionalApplicationEntity.isPresent()) {
            return RestResult.error(ERROR_NOT_EXIST);
        }
        applicationEntityRepository.delete(optionalApplicationEntity.get());
        // 应用删除后，它在关系对应表里的“可见公司”记录也一并删除，避免留下孤儿数据
        applicationCompanyRepository.deleteByApplicationId(targetId);
        int type = optionalApplicationEntity.get().getType();
        if (type == 0 || type == 1) {
            GeneralAdmin.destroyChannel(optionalApplicationEntity.get().getTargetId());
        }
        if (type == 0 || type == 2) {
            UserAdmin.destroyRobot(optionalApplicationEntity.get().getTargetId());
        }
        return RestResult.ok(null);
    }

    @Override
    public RestResult uploadMedia(MultipartFile file) throws Exception {
        if(ossType == -1){
            return RestResult.error(ERROR_CODE_NOT_CONFIG_OSS);
        }
        String originalFilename = file.getOriginalFilename();
        String suffix = "";
        String prefix = UUID.randomUUID().toString();
        if (originalFilename != null && originalFilename.contains(".")) {
            suffix = originalFilename.substring(originalFilename.lastIndexOf(".")).toLowerCase(Locale.ROOT);
        }

        //限制只能上传图片。Content-Type 是客户端自己声明的，不可信，扩展名必须在白名单内：
        //一是避免 html/svg 等可执行脚本的文件存到对象存储上，二是避免文件名里的 ../ 等字符拼进对象 key
        String contentType = file.getContentType();
        if (!IMAGE_SUFFIXES.contains(suffix) || contentType == null || !contentType.startsWith("image/")) {
            return RestResult.result(ERROR_INVALID_PARAMETER, "只能上传图片文件");
        }

        String fileName = prefix + suffix;
        File localFile = File.createTempFile(prefix, suffix);

        try {
            file.transferTo(localFile);
        } catch (IOException e) {
            e.printStackTrace();
            localFile.delete();
            return RestResult.error(ERROR_SERVER_ERROR);
        }

        String bucket = ossBucket;
        String bucketDomain = ossBucketDomain;


        String url = buildMediaUrl(bucketDomain, fileName);
        if (ossType == 1) {
            //构造一个带指定 Region 对象的配置类
            Configuration cfg = new Configuration(Region.region0());
            //...其他参数参考类注释
            UploadManager uploadManager = new UploadManager(cfg);
            //...生成上传凭证，然后准备上传

            //如果是Windows情况下，格式是 D:\\qiniu\\test.png
            String localFilePath = localFile.getAbsolutePath();
            //默认不指定key的情况下，以文件内容的hash值作为文件名
            String key = fileName;
            Auth auth = Auth.create(ossAccessKey, ossSecretKey);
            String upToken = auth.uploadToken(bucket);
            try {
                Response response = uploadManager.put(localFilePath, key, upToken);
                //解析上传成功的结果
                DefaultPutRet putRet = new Gson().fromJson(response.bodyString(), DefaultPutRet.class);
                System.out.println(putRet.key);
                System.out.println(putRet.hash);
            } catch (QiniuException ex) {
                Response r = ex.response;
                System.err.println(r.toString());
                try {
                    System.err.println(r.bodyString());
                } catch (QiniuException ex2) {
                    //ignore
                }
                return RestResult.error(ERROR_SERVER_ERROR);
            }
        } else if (ossType == 2) {
            // 创建OSSClient实例。
            OSS ossClient = new OSSClientBuilder().build(ossUrl, ossAccessKey, ossSecretKey);

            // 创建PutObjectRequest对象。
            PutObjectRequest putObjectRequest = new PutObjectRequest(bucket, fileName, localFile);

            // 上传文件。
            try {
                ossClient.putObject(putObjectRequest);
            } catch (OSSException | ClientException e) {
                e.printStackTrace();
                return RestResult.error(ERROR_SERVER_ERROR);
            }
            // 关闭OSSClient。
            ossClient.shutdown();
        } else if (ossType == 3) {
            try (InputStream inputStream = new FileInputStream(localFile);
                 MinioClient minioClient = new MinioClient.Builder().endpoint(ossUrl).credentials(ossAccessKey, ossSecretKey).build();
            ) {
                minioClient.putObject(new PutObjectArgs.Builder()
                    .bucket(bucket)
                    .object(fileName)
                    .stream(inputStream, file.getSize(), 0)
                    .build());
            } catch (MinioException e) {
                System.out.println("Error occurred: " + e);
                return RestResult.error(ERROR_SERVER_ERROR);
            } catch (NoSuchAlgorithmException | IOException | InvalidKeyException e) {
                e.printStackTrace();
                return RestResult.error(ERROR_SERVER_ERROR);
            } catch (Exception e) {
                e.printStackTrace();
                return RestResult.error(ERROR_SERVER_ERROR);
            }
        } else if (ossType == 4) {
            localFile.delete();
            return RestResult.error(ERROR_SERVER_NOT_IMPLEMENT);
        } else if (ossType == 5) {
            COSCredentials cred = new BasicCOSCredentials(ossAccessKey, ossSecretKey);
            ClientConfig clientConfig = new ClientConfig();
            String[] ss = ossUrl.split("\\.");
            if (ss.length > 3) {
                if (!ss[1].equals("accelerate")) {
                    clientConfig.setRegion(new com.qcloud.cos.region.Region(ss[1]));
                } else {
                    clientConfig.setRegion(new com.qcloud.cos.region.Region("ap-shanghai"));
                    try {
                        URL u = new URL(ossUrl);
                        clientConfig.setEndPointSuffix(u.getHost());
                    } catch (MalformedURLException e) {
                        e.printStackTrace();
                        return RestResult.error(ERROR_SERVER_ERROR);
                    }
                }
            }

            clientConfig.setHttpProtocol(HttpProtocol.https);
            COSClient cosClient = new COSClient(cred, clientConfig);

            try {
                cosClient.putObject(bucket, fileName, localFile.getAbsoluteFile());
            } catch (CosClientException e) {
                e.printStackTrace();
                return RestResult.error(ERROR_SERVER_ERROR);
            } finally {
                cosClient.shutdown();
            }
        } else {
            localFile.delete();
            return RestResult.error(ERROR_CODE_NOT_CONFIG_OSS);
        }

        UploadFileResponse response = new UploadFileResponse();
        response.setUrl(url);
        localFile.delete();
        return RestResult.ok(response);
    }

    //拼接 bucketDomain 和文件名，避免重复斜杠
    private String buildMediaUrl(String bucketDomain, String fileName) {
        if (bucketDomain == null) {
            bucketDomain = "";
        }
        if (bucketDomain.endsWith("/")) {
            return bucketDomain + fileName;
        }
        return bucketDomain + "/" + fileName;
    }

    @Override
    public RestResult getApplication(String targetId) {
        Optional<ApplicationEntity> optionalApplicationEntity = applicationEntityRepository.findByTargetId(targetId);
        if (!optionalApplicationEntity.isPresent()) {
            return RestResult.error(ERROR_NOT_EXIST);
        }
        ApplicationEntity entity = optionalApplicationEntity.get();

        Subject subject = SecurityUtils.getSubject();
        boolean fullInfo = subject.isAuthenticated() && subject.isPermitted("user:admin");

        // 客户端只能拿到自己公司可见的应用，避免绕过列表接口直接按 targetId 拉取到别的公司的应用
        if (!fullInfo && !applicationVisibilityService.isVisible(entity, getUserId())) {
            return RestResult.error(ERROR_NOT_EXIST);
        }

        PojoApplicationEntity pojoApplicationEntity = convertApplicationEntity(entity, fullInfo);
        // 只有启用了多公司能力时才返回 companyIds，保持未配置数据源时的旧响应结构
        if (fullInfo && applicationVisibilityService.isCompanyScopeEnabled()) {
            pojoApplicationEntity.companyIds = applicationVisibilityService.loadAssignedCompanyIds(targetId);
        }

        return RestResult.ok(pojoApplicationEntity);
    }

    @Override
    public RestResult listApplication(int type) {
        Subject subject = SecurityUtils.getSubject();
        boolean fullInfo = subject.isAuthenticated() && subject.isPermitted("user:admin");

        if (type < -1 || type > 3) {
            return RestResult.error(ERROR_CODE_APPLICATION_TYPE_INVALID);
        }

        // 客户端（非管理员）需要按公司过滤；管理员看全部，并额外返回分配关系用于展示/编辑
        String userId = fullInfo ? null : getUserId();

        List<ApplicationEntity> candidates = new ArrayList<>();
        applicationEntityRepository.findAll().forEach(entity -> {
            // type 0(应用)查询时，同时返回 type 3(纯网页应用)，二者都会展示在客户端工作台
            if (type == -1 || entity.getType() == type || (type == 0 && entity.getType() == 3)) {
                candidates.add(entity);
            }
        });

        // 一次性把分配关系读出来，避免逐条应用查询（N+1）
        Set<String> candidateIds = new HashSet<>();
        for (ApplicationEntity entity : candidates) {
            if (entity.getTargetId() != null) {
                candidateIds.add(entity.getTargetId());
            }
        }
        Map<String, List<Integer>> assignmentMap = Collections.emptyMap();
        if (fullInfo || applicationVisibilityService.isCompanyScopeEnabled()) {
            assignmentMap = applicationVisibilityService.loadAssignments(candidateIds);
        }

        List<PojoApplicationEntity> list = new ArrayList<>();
        for (ApplicationEntity entity : candidates) {
            List<Integer> assigned = assignmentMap.get(entity.getTargetId());
            if (assigned == null) {
                assigned = Collections.emptyList();
            }
            if (!fullInfo && !applicationVisibilityService.isVisible(entity, userId, assigned)) {
                continue;
            }
            PojoApplicationEntity pojo = convertApplicationEntity(entity, fullInfo);
            if (fullInfo && applicationVisibilityService.isCompanyScopeEnabled()) {
                pojo.companyIds = assigned;
            }
            list.add(pojo);
        }

        return RestResult.ok(list);
    }

    @Override
    public RestResult listGlobalApplication() {
        Subject subject = SecurityUtils.getSubject();
        boolean fullInfo = subject.isAuthenticated() && subject.isPermitted("user:admin");
        String userId = fullInfo ? null : getUserId();

        List<ApplicationEntity> candidates = new ArrayList<>();
        applicationEntityRepository.findAllGlobalEntity().forEach(candidates::add);

        // 全局应用同样要按公司分配过滤：global 只表示「分配到的公司内全员可见」，
        // 不再是跨公司的可见性豁免。未分配时仍按规则对所有公司可见。
        List<ApplicationEntity> visibleEntities = fullInfo
                ? candidates
                : applicationVisibilityService.filterVisible(candidates, userId);

        List<PojoApplicationEntity> list = new ArrayList<>();
        for (ApplicationEntity entity : visibleEntities) {
            PojoApplicationEntity pojo = convertApplicationEntity(entity, fullInfo);
            if (fullInfo && applicationVisibilityService.isCompanyScopeEnabled()) {
                pojo.companyIds = applicationVisibilityService.loadAssignedCompanyIds(entity.getTargetId());
            }
            list.add(pojo);
        }
        return RestResult.ok(list);
    }

    @Override
    public RestResult favApplication(String targetId) {
        // 客户端只能收藏自己可见的应用，避免收藏到别的公司的应用（即使收藏了列表也会再过滤）
        Optional<ApplicationEntity> optionalApplicationEntity = applicationEntityRepository.findByTargetId(targetId);
        if (!optionalApplicationEntity.isPresent()) {
            return RestResult.error(ERROR_NOT_EXIST);
        }
        Subject subject = SecurityUtils.getSubject();
        boolean fullInfo = subject.isAuthenticated() && subject.isPermitted("user:admin");
        if (!fullInfo && !applicationVisibilityService.isVisible(optionalApplicationEntity.get(), getUserId())) {
            return RestResult.error(ERROR_NOT_EXIST);
        }

        UserApplication userApplication = new UserApplication();
        userApplication.userId = getUserId();
        userApplication.applicationId = targetId;
        userApplicationRepository.save(userApplication);
        return RestResult.ok(null);
    }

    @Override
    public RestResult unfavApplication(String targetId) {
        UserApplication userApplication = new UserApplication();
        userApplication.userId = getUserId();
        userApplication.applicationId = targetId;
        userApplicationRepository.delete(userApplication);
        return RestResult.ok(null);
    }

    @Override
    public RestResult getFavApplications() {
        Subject subject = SecurityUtils.getSubject();
        boolean fullInfo = subject.isAuthenticated() && subject.isPermitted("user:admin");
        String userId = getUserId();

        List<ApplicationEntityDTO> applicationEntityDTOS = userApplicationRepository.getUserApplications(userId);
        List<ApplicationEntity> entities = new ArrayList<>();
        applicationEntityDTOS.forEach(dto -> {
            ApplicationEntity entity = new ApplicationEntity();
            entity.setTargetId(dto.getTarget_id());
            entity.setName(dto.getName());
            entity.setDescription(dto.getDescription());
            entity.setPortraitUrl(dto.getPortrait_url());
            entity.setMobileUrl(dto.getMobile_url());
            entity.setDesktopUrl(dto.getDesktop_url());
            entity.setGlobal(dto.isGlobal());
            entity.setUpdateDt(dto.getUpdate_dt());
            entity.setCreateDt(dto.getCreate_dt());
            entities.add(entity);
        });

        // 收藏记录可能早于分配变更：应用后来被分配给别的公司后，当前用户不应再看到它
        List<ApplicationEntity> visibleEntities = fullInfo
                ? entities
                : applicationVisibilityService.filterVisible(entities, userId);
        return RestResult.ok(visibleEntities);
    }

    @Override
    public RestResult listCompanies() {
        CompanyListResponse response = new CompanyListResponse();
        response.enabled = companyService.isEnabled();
        List<CompanyPojo> companies = new ArrayList<>();
        for (OrgCompanyEntity company : companyService.listCompanies()) {
            CompanyPojo pojo = new CompanyPojo();
            pojo.companyId = company.id;
            pojo.name = company.name;
            pojo.status = company.status;
            companies.add(pojo);
        }
        response.companies = companies;
        return RestResult.ok(response);
    }

    @Override
    public RestResult getApplicationCompanies(String targetId) {
        if (StringUtils.isNullOrEmpty(targetId)) {
            return RestResult.error(ERROR_INVALID_PARAMETER);
        }
        Optional<ApplicationEntity> optional = applicationEntityRepository.findByTargetId(targetId);
        if (!optional.isPresent()) {
            return RestResult.error(ERROR_NOT_EXIST);
        }
        ApplicationCompanyResponse response = new ApplicationCompanyResponse();
        response.targetId = targetId;
        response.global = optional.get().isGlobal();
        response.companyIds = applicationVisibilityService.loadAssignedCompanyIds(targetId);
        return RestResult.ok(response);
    }

    @Override
    public RestResult assignApplicationCompanies(String targetId, List<Integer> companyIds) {
        if (StringUtils.isNullOrEmpty(targetId)) {
            return RestResult.error(ERROR_INVALID_PARAMETER);
        }
        if (!applicationEntityRepository.findByTargetId(targetId).isPresent()) {
            return RestResult.error(ERROR_NOT_EXIST);
        }
        // companyIds 为 null 表示不修改；空列表表示不再分配给任何公司（配置了组织库时客户端不可见）
        if (companyIds == null) {
            return RestResult.ok(null);
        }

        // 只接受组织架构服务里真实存在的公司，避免写入脏数据
        Set<Integer> validCompanyIds = new HashSet<>();
        for (OrgCompanyEntity company : companyService.listCompanies()) {
            validCompanyIds.add(company.id);
        }
        List<Integer> toSave = new ArrayList<>();
        for (Integer companyId : companyIds) {
            if (companyId == null) {
                continue;
            }
            if (!validCompanyIds.contains(companyId)) {
                return RestResult.error(ERROR_INVALID_PARAMETER);
            }
            if (!toSave.contains(companyId)) {
                toSave.add(companyId);
            }
        }

        // 覆盖式保存：先清空该应用的关系，再写入勾选的公司
        applicationCompanyRepository.deleteByApplicationId(targetId);
        if (!toSave.isEmpty()) {
            List<ApplicationCompany> rows = new ArrayList<>(toSave.size());
            for (Integer companyId : toSave) {
                rows.add(new ApplicationCompany(targetId, companyId));
            }
            applicationCompanyRepository.saveAll(rows);
        }
        return RestResult.ok(null);
    }

    @Override
    public RestResult addCompanyApplications(int companyId, List<String> targetIds) {
        if (companyId <= 0 || targetIds == null || targetIds.isEmpty()) {
            return RestResult.error(ERROR_INVALID_PARAMETER);
        }
        // 公司必须存在于组织架构服务里
        boolean companyExists = false;
        for (OrgCompanyEntity company : companyService.listCompanies()) {
            if (company.id == companyId) {
                companyExists = true;
                break;
            }
        }
        if (!companyExists) {
            return RestResult.error(ERROR_INVALID_PARAMETER);
        }

        List<ApplicationCompany> toSave = new ArrayList<>();
        for (String targetId : targetIds) {
            if (StringUtils.isNullOrEmpty(targetId)) {
                continue;
            }
            Optional<ApplicationEntity> optionalApplication = applicationEntityRepository.findByTargetId(targetId);
            if (!optionalApplication.isPresent()) {
                return RestResult.error(ERROR_NOT_EXIST);
            }
            // 公司维度只管理「应用」（type 0 普通应用 / 3 纯网页应用）
            int type = optionalApplication.get().getType();
            if (type != 0 && type != 3) {
                return RestResult.error(ERROR_CODE_APPLICATION_TYPE_INVALID);
            }
            // 已关联的忽略，保证接口幂等
            if (!applicationCompanyRepository.findByApplicationIdAndCompanyId(targetId, companyId).isPresent()) {
                toSave.add(new ApplicationCompany(targetId, companyId));
            }
        }
        if (!toSave.isEmpty()) {
            applicationCompanyRepository.saveAll(toSave);
        }
        return RestResult.ok(null);
    }

    @Override
    public RestResult removeCompanyApplication(int companyId, String targetId) {
        if (companyId <= 0 || StringUtils.isNullOrEmpty(targetId)) {
            return RestResult.error(ERROR_INVALID_PARAMETER);
        }
        if (!applicationEntityRepository.findByTargetId(targetId).isPresent()) {
            return RestResult.error(ERROR_NOT_EXIST);
        }
        applicationCompanyRepository.deleteByApplicationIdAndCompanyId(targetId, companyId);
        return RestResult.ok(null);
    }

    private ApplicationEntity convertApplicationPojo(PojoApplicationEntity pojoApplicationEntity) {
        ApplicationEntity entity = new ApplicationEntity();
        entity.setTargetId(pojoApplicationEntity.targetId);
        entity.setSecret(pojoApplicationEntity.secret);
        entity.setName(pojoApplicationEntity.name);
        entity.setDescription(pojoApplicationEntity.description);
        entity.setPortraitUrl(pojoApplicationEntity.portraitUrl);
        entity.setMobileUrl(pojoApplicationEntity.mobileUrl);
        entity.setDesktopUrl(pojoApplicationEntity.desktopUrl);
        entity.setServerUrl(pojoApplicationEntity.serverUrl);
        entity.setGlobal(pojoApplicationEntity.global);
        entity.setType(pojoApplicationEntity.type);
        entity.setCreateDt(pojoApplicationEntity.createDt);
        entity.setUpdateDt(pojoApplicationEntity.updateDt);
        return entity;
    }

    private PojoApplicationEntity convertApplicationEntity(ApplicationEntity entity, boolean fullInfo) {
        PojoApplicationEntity pojoApplicationEntity = new PojoApplicationEntity();
        pojoApplicationEntity.targetId = entity.getTargetId();
        if (fullInfo) {
            pojoApplicationEntity.secret = entity.getSecret();
            pojoApplicationEntity.serverUrl = entity.getServerUrl();
        }
        pojoApplicationEntity.name = entity.getName();
        pojoApplicationEntity.description = entity.getDescription();
        pojoApplicationEntity.portraitUrl = entity.getPortraitUrl();
        pojoApplicationEntity.mobileUrl = entity.getMobileUrl();
        pojoApplicationEntity.desktopUrl = entity.getDesktopUrl();
        pojoApplicationEntity.global = entity.isGlobal();
        pojoApplicationEntity.type = entity.getType();
        pojoApplicationEntity.updateDt = entity.getUpdateDt();
        pojoApplicationEntity.createDt = entity.getCreateDt();
        return pojoApplicationEntity;
    }

    private void sendTextMessage(String fromUser, String toUser, String text) {
        Conversation conversation = new Conversation();
        conversation.setTarget(toUser);
        conversation.setType(ProtoConstants.ConversationType.ConversationType_Private);
        MessagePayload payload = new MessagePayload();
        payload.setType(1);
        payload.setSearchableContent(text);


        try {
            IMResult<SendMessageResult> resultSendMessage = MessageAdmin.sendMessage(fromUser, conversation, payload);
            if (resultSendMessage != null && resultSendMessage.getErrorCode() == ErrorCode.ERROR_CODE_SUCCESS) {
                LOG.info("send message success");
            } else {
                LOG.error("send message error {}", resultSendMessage != null ? resultSendMessage.getErrorCode().code : "unknown");
            }
        } catch (Exception e) {
            e.printStackTrace();
            LOG.error("send message error {}", e.getLocalizedMessage());
        }

    }
}
