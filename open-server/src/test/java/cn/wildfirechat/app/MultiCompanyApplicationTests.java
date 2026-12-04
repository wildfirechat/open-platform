package cn.wildfirechat.app;

import cn.wildfirechat.app.jpa.ApplicationCompany;
import cn.wildfirechat.app.jpa.ApplicationCompanyRepository;
import cn.wildfirechat.app.jpa.ApplicationEntity;
import cn.wildfirechat.app.jpa.ApplicationEntityRepository;
import cn.wildfirechat.app.jpa.UserApplication;
import cn.wildfirechat.app.jpa.UserApplicationRepository;
import cn.wildfirechat.app.pojo.CompanyListResponse;
import cn.wildfirechat.app.pojo.CompanyPojo;
import cn.wildfirechat.app.pojo.PojoApplicationEntity;
import cn.wildfirechat.app.service.CompanyService;
import org.apache.shiro.subject.Subject;
import org.apache.shiro.util.ThreadContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import javax.sql.DataSource;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 多公司支持集成测试：主数据源 + 组织架构服务第二数据源（H2 内存库）。
 *
 * <p>验证：公司列表从组织库读取、客户端应用列表按公司过滤、应用分配覆盖/取消、
 * 全局应用不受分配影响、收藏列表过滤、删除应用级联清理关系表。</p>
 *
 * <p>组织架构服务的表由测试直接建在 H2 上（生产环境该数据源只读、hbm2ddl=none，
 * 表由 organization-server 自己维护）。</p>
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE, properties = {
        "spring.datasource.url=jdbc:h2:mem:open_primary;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1;DB_CLOSE_ON_EXIT=FALSE",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.org-datasource.hikari.jdbc-url=jdbc:h2:mem:open_org;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1;DB_CLOSE_ON_EXIT=FALSE",
        "spring.org-datasource.hikari.username=sa",
        "spring.org-datasource.hikari.password=",
        "spring.org-datasource.hikari.driver-class-name=org.h2.Driver",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.sql.init.mode=never",
        "server.port=0"
})
public class MultiCompanyApplicationTests {

    private static final int COMPANY_A = 100;
    private static final int COMPANY_B = 200;

    @Autowired
    private Service service;
    @Autowired
    private ApplicationEntityRepository applicationEntityRepository;
    @Autowired
    private ApplicationCompanyRepository applicationCompanyRepository;
    @Autowired
    private UserApplicationRepository userApplicationRepository;
    @Autowired
    private CompanyService companyService;

    @Autowired
    @Qualifier("orgDataSource")
    private DataSource orgDataSource;

    private JdbcTemplate orgJdbcTemplate;

    @BeforeEach
    public void setUp() {
        orgJdbcTemplate = new JdbcTemplate(orgDataSource);
        // 组织架构服务的表结构（只读数据源生产上不会自己建表，测试里手工建）
        orgJdbcTemplate.execute("create table if not exists t_organization ("
                + "id int primary key, parent_id int, company_id int, org_type int, status int, sort int, name varchar(64))");
        orgJdbcTemplate.execute("create table if not exists t_employment ("
                + "employee_id varchar(64), company_id int, status int, primary key (employee_id, company_id))");
        orgJdbcTemplate.update("delete from t_organization");
        orgJdbcTemplate.update("delete from t_employment");

        // 两家公司
        orgJdbcTemplate.update("insert into t_organization (id,parent_id,company_id,org_type,status,sort,name) "
                + "values (?,0,?,0,0,1,'公司A')", COMPANY_A, COMPANY_A);
        orgJdbcTemplate.update("insert into t_organization (id,parent_id,company_id,org_type,status,sort,name) "
                + "values (?,0,?,0,0,2,'公司B')", COMPANY_B, COMPANY_B);
        // userA 在职公司A；userB 在职公司B；userC 没有任职
        orgJdbcTemplate.update("insert into t_employment (employee_id,company_id,status) values ('userA',?,0)", COMPANY_A);
        orgJdbcTemplate.update("insert into t_employment (employee_id,company_id,status) values ('userB',?,0)", COMPANY_B);

        // 清理开放平台自己的数据
        userApplicationRepository.deleteAll();
        applicationCompanyRepository.deleteAll();
        applicationEntityRepository.deleteAll();
    }

    @AfterEach
    public void tearDown() {
        ThreadContext.unbindSubject();
    }

    // ------------------------------------------------------------------ 测试

    @Test
    public void companyListComesFromOrganizationDatasource() {
        ThreadContext.bind(adminSubject());

        RestResult result = service.listCompanies();
        assertEquals(0, result.getCode());

        CompanyListResponse response = (CompanyListResponse) result.getResult();
        assertTrue(response.enabled, "配置了组织架构数据源时 enabled 应为 true");
        assertEquals(2, response.companies.size());
        assertEquals(COMPANY_A, response.companies.get(0).companyId);
        assertEquals("公司A", response.companies.get(0).name);
        assertEquals(COMPANY_B, response.companies.get(1).companyId);
    }

    @Test
    public void companyScopeIsEnabledWhenOrgDatasourceConfigured() {
        assertTrue(companyService.isEnabled());
        assertEquals(Arrays.asList(COMPANY_A), companyService.getActiveCompanyIds("userA"));
        assertEquals(Arrays.asList(COMPANY_B), companyService.getActiveCompanyIds("userB"));
        assertTrue(companyService.getActiveCompanyIds("userC").isEmpty());
    }

    @Test
    public void unassignedApplicationInvisibleWhenOrgDatasourceConfigured() {
        createApplication("app-unassigned", false, 0);

        // 配置了组织架构数据源时，未分配的应用对所有客户端都不可见（管理后台仍能看到）
        assertTrue(listVisibleApplicationIds(clientSubject("userA")).isEmpty());
        assertTrue(listVisibleApplicationIds(clientSubject("userB")).isEmpty());
        assertTrue(listVisibleApplicationIds(clientSubject("userC")).isEmpty());
        assertTrue(listVisibleApplicationIds(anonymousSubject()).isEmpty());
    }

    @Test
    public void assignedApplicationOnlyVisibleToAssignedCompany() {
        createApplication("app-for-a", false, 0);
        assign("app-for-a", Collections.singletonList(COMPANY_A));

        assertEquals(Collections.singletonList("app-for-a"), listVisibleApplicationIds(clientSubject("userA")));
        // 公司B的员工看不到分配给公司A的应用
        assertTrue(listVisibleApplicationIds(clientSubject("userB")).isEmpty());
        // 未登录用户看不到已分配应用（前端登录成功后才会重新拉取列表）
        assertTrue(listVisibleApplicationIds(anonymousSubject()).isEmpty());
    }

    @Test
    public void unassignedGlobalApplicationInvisibleWhenOrgDatasourceConfigured() {
        createApplication("app-global", true, 0);

        // 未分配的全局应用同样对所有客户端不可见（需先在后台分配公司）
        assertTrue(listVisibleApplicationIds(clientSubject("userA")).isEmpty());
        assertTrue(listVisibleApplicationIds(clientSubject("userB")).isEmpty());
        assertTrue(listVisibleApplicationIds(anonymousSubject()).isEmpty());
    }

    @Test
    public void assignedGlobalApplicationOnlyVisibleToAssignedCompany() {
        createApplication("app-global", true, 0);
        assign("app-global", Collections.singletonList(COMPANY_A));

        // global 只表示“分配到的公司内全员可见”，不再是跨公司的可见性豁免
        assertEquals(Collections.singletonList("app-global"), listVisibleApplicationIds(clientSubject("userA")));
        assertTrue(listVisibleApplicationIds(clientSubject("userB")).isEmpty());
        assertTrue(listVisibleApplicationIds(anonymousSubject()).isEmpty());
    }

    @Test
    public void listGlobalApplicationFiltersByCompanyForClient() {
        createApplication("global-for-a", true, 0);
        assign("global-for-a", Collections.singletonList(COMPANY_A));
        createApplication("global-for-b", true, 0);
        assign("global-for-b", Collections.singletonList(COMPANY_B));
        createApplication("global-unassigned", true, 0);

        // 公司B用户：只看到分配给公司B的全局应用；分配给公司A的、未分配的都看不到
        ThreadContext.bind(clientSubject("userB"));
        RestResult result = service.listGlobalApplication();
        assertEquals(0, result.getCode());
        @SuppressWarnings("unchecked")
        List<PojoApplicationEntity> list = (List<PojoApplicationEntity>) result.getResult();
        List<String> ids = new ArrayList<>();
        for (PojoApplicationEntity pojo : list) {
            ids.add(pojo.targetId);
        }
        assertEquals(Collections.singletonList("global-for-b"), ids);
    }

    @Test
    public void adminSeesAllApplicationsWithAssignments() {
        createApplication("app-unassigned", false, 0);
        createApplication("app-for-a", false, 0);
        assign("app-for-a", Collections.singletonList(COMPANY_A));

        ThreadContext.bind(adminSubject());
        RestResult result = service.listApplication(-1);
        assertEquals(0, result.getCode());

        @SuppressWarnings("unchecked")
        List<PojoApplicationEntity> list = (List<PojoApplicationEntity>) result.getResult();
        assertEquals(2, list.size(), "管理员应看到全部应用，不受公司过滤影响");
        for (PojoApplicationEntity pojo : list) {
            assertNotNull(pojo.companyIds, "管理员列表应返回分配关系");
            if ("app-for-a".equals(pojo.targetId)) {
                assertEquals(Collections.singletonList(COMPANY_A), pojo.companyIds);
            } else {
                assertTrue(pojo.companyIds.isEmpty(), "未分配应用应返回空列表");
            }
        }
    }

    @Test
    public void assignIsOverwriteAndEmptyListClearsAssignment() {
        createApplication("app-1", false, 0);

        ThreadContext.bind(adminSubject());
        assertEquals(0, service.assignApplicationCompanies("app-1", Collections.singletonList(COMPANY_A)).getCode());
        assertEquals(1, applicationCompanyRepository.findByApplicationId("app-1").size());

        // 覆盖式保存
        assertEquals(0, service.assignApplicationCompanies("app-1",
                Arrays.asList(COMPANY_A, COMPANY_B)).getCode());
        assertEquals(2, applicationCompanyRepository.findByApplicationId("app-1").size());

        // 空列表 = 不再分配给任何公司（配置了组织库时客户端不可见）
        assertEquals(0, service.assignApplicationCompanies("app-1", Collections.emptyList()).getCode());
        assertTrue(applicationCompanyRepository.findByApplicationId("app-1").isEmpty());
        assertTrue(listVisibleApplicationIds(clientSubject("userB")).isEmpty());
    }

    @Test
    public void addCompanyApplicationsLinksAppsToCompany() {
        createApplication("app-1", false, 0);
        createApplication("app-2", false, 0);

        ThreadContext.bind(adminSubject());
        RestResult result = service.addCompanyApplications(COMPANY_A, Arrays.asList("app-1", "app-2"));
        assertEquals(0, result.getCode(), result.getMessage());
        assertEquals(2, applicationCompanyRepository.findByCompanyId(COMPANY_A).size());

        // 公司A员工看到两个应用，公司B员工看不到
        assertEquals(Arrays.asList("app-1", "app-2"), listVisibleApplicationIds(clientSubject("userA")));
        assertTrue(listVisibleApplicationIds(clientSubject("userB")).isEmpty());
    }

    @Test
    public void addCompanyApplicationsIsIdempotent() {
        createApplication("app-1", false, 0);

        ThreadContext.bind(adminSubject());
        assertEquals(0, service.addCompanyApplications(COMPANY_A, Collections.singletonList("app-1")).getCode());
        assertEquals(0, service.addCompanyApplications(COMPANY_A, Collections.singletonList("app-1")).getCode());
        assertEquals(1, applicationCompanyRepository.findByCompanyId(COMPANY_A).size());
    }

    @Test
    public void removeCompanyApplicationUnlinksAppFromCompany() {
        createApplication("app-1", false, 0);
        ThreadContext.bind(adminSubject());
        assertEquals(0, service.addCompanyApplications(COMPANY_A, Collections.singletonList("app-1")).getCode());
        assertEquals(1, applicationCompanyRepository.findByCompanyId(COMPANY_A).size());

        assertEquals(0, service.removeCompanyApplication(COMPANY_A, "app-1").getCode());
        assertTrue(applicationCompanyRepository.findByCompanyId(COMPANY_A).isEmpty());
        assertTrue(listVisibleApplicationIds(clientSubject("userA")).isEmpty());
    }

    @Test
    public void addCompanyApplicationsValidatesCompanyAndAppType() {
        createApplication("app-1", false, 0);
        createApplication("channel-1", false, 1);

        ThreadContext.bind(adminSubject());
        // 公司不存在
        assertEquals(RestResult.RestCode.ERROR_INVALID_PARAMETER.code,
                service.addCompanyApplications(9999, Collections.singletonList("app-1")).getCode());
        // 应用不存在
        assertEquals(RestResult.RestCode.ERROR_NOT_EXIST.code,
                service.addCompanyApplications(COMPANY_A, Collections.singletonList("not-exist")).getCode());
        // 频道/机器人不参与公司关联
        assertEquals(RestResult.RestCode.ERROR_CODE_APPLICATION_TYPE_INVALID.code,
                service.addCompanyApplications(COMPANY_A, Collections.singletonList("channel-1")).getCode());
    }

    @Test
    public void assignRejectsCompanyThatDoesNotExist() {
        createApplication("app-1", false, 0);
        ThreadContext.bind(adminSubject());
        RestResult result = service.assignApplicationCompanies("app-1", Collections.singletonList(9999));
        assertEquals(RestResult.RestCode.ERROR_INVALID_PARAMETER.code, result.getCode());
        assertTrue(applicationCompanyRepository.findByApplicationId("app-1").isEmpty());
    }

    @Test
    public void getApplicationEnforcesCompanyVisibilityForClient() {
        createApplication("app-for-a", false, 0);
        assign("app-for-a", Collections.singletonList(COMPANY_A));

        ThreadContext.bind(clientSubject("userA"));
        assertEquals(0, service.getApplication("app-for-a").getCode());

        ThreadContext.bind(clientSubject("userB"));
        assertEquals(RestResult.RestCode.ERROR_NOT_EXIST.code, service.getApplication("app-for-a").getCode());

        // 管理员不受限制
        ThreadContext.bind(adminSubject());
        assertEquals(0, service.getApplication("app-for-a").getCode());
    }

    @Test
    public void favoriteListFiltersInvisibleApplications() {
        createApplication("app-for-a", false, 0);
        assign("app-for-a", Collections.singletonList(COMPANY_A));

        UserApplication favoriteByB = new UserApplication();
        favoriteByB.userId = "userB";
        favoriteByB.applicationId = "app-for-a";
        userApplicationRepository.save(favoriteByB);

        ThreadContext.bind(clientSubject("userB"));
        RestResult forB = service.getFavApplications();
        assertEquals(0, forB.getCode());
        assertTrue(((List<?>) forB.getResult()).isEmpty(), "应用改分配给公司A后，公司B用户的收藏不应再返回它");

        UserApplication favoriteByA = new UserApplication();
        favoriteByA.userId = "userA";
        favoriteByA.applicationId = "app-for-a";
        userApplicationRepository.save(favoriteByA);

        ThreadContext.bind(clientSubject("userA"));
        RestResult forA = service.getFavApplications();
        assertEquals(0, forA.getCode());
        assertEquals(1, ((List<?>) forA.getResult()).size());
    }

    @Test
    public void deleteApplicationCascadesAssignmentRows() {
        createApplication("app-for-a", false, 3);
        assign("app-for-a", Collections.singletonList(COMPANY_A));
        assertEquals(1, applicationCompanyRepository.findByApplicationId("app-for-a").size());

        assertDoesNotThrow(() -> service.deleteApplication("app-for-a"));
        assertTrue(applicationCompanyRepository.findByApplicationId("app-for-a").isEmpty(),
                "删除应用时应一并删除关系对应表里的记录");
    }

    @Test
    public void listCompaniesReturnsDisabledFlagWhenOrgDatasourceIsConfigured() {
        // 配置了数据源但组织库里没有公司时，enabled 仍为 true，companies 为空
        orgJdbcTemplate.update("delete from t_organization");
        ThreadContext.bind(adminSubject());
        CompanyListResponse response = (CompanyListResponse) service.listCompanies().getResult();
        assertTrue(response.enabled);
        assertTrue(response.companies.isEmpty());
    }

    // ------------------------------------------------------------------ 夹具

    private ApplicationEntity createApplication(String targetId, boolean global, int type) {
        ApplicationEntity entity = new ApplicationEntity();
        entity.setTargetId(targetId);
        entity.setSecret("secret-" + targetId);
        entity.setName("应用-" + targetId);
        entity.setDescription("描述");
        entity.setPortraitUrl("http://example.com/icon.png");
        entity.setMobileUrl("http://example.com/mobile");
        entity.setDesktopUrl("http://example.com/desktop");
        entity.setServerUrl("http://example.com");
        entity.setGlobal(global);
        entity.setType(type);
        long now = System.currentTimeMillis();
        entity.setCreateDt(now);
        entity.setUpdateDt(now);
        return applicationEntityRepository.save(entity);
    }

    private void assign(String targetId, List<Integer> companyIds) {
        ThreadContext.bind(adminSubject());
        RestResult result = service.assignApplicationCompanies(targetId, companyIds);
        assertEquals(0, result.getCode(), "应用分配失败: " + result.getMessage());
    }

    private List<String> listVisibleApplicationIds(Subject subject) {
        ThreadContext.bind(subject);
        RestResult result = service.listApplication(0);
        assertEquals(0, result.getCode());
        @SuppressWarnings("unchecked")
        List<PojoApplicationEntity> list = (List<PojoApplicationEntity>) result.getResult();
        List<String> ids = new ArrayList<>();
        for (PojoApplicationEntity pojo : list) {
            ids.add(pojo.targetId);
        }
        return ids;
    }

    private Subject clientSubject(String userId) {
        Subject subject = mock(Subject.class);
        when(subject.isAuthenticated()).thenReturn(true);
        when(subject.getPrincipal()).thenReturn(userId);
        when(subject.isPermitted(anyString())).thenReturn(false);
        return subject;
    }

    private Subject adminSubject() {
        Subject subject = mock(Subject.class);
        when(subject.isAuthenticated()).thenReturn(true);
        when(subject.getPrincipal()).thenReturn("admin");
        when(subject.isPermitted(anyString())).thenReturn(true);
        return subject;
    }

    private Subject anonymousSubject() {
        Subject subject = mock(Subject.class);
        when(subject.isAuthenticated()).thenReturn(false);
        when(subject.isPermitted(anyString())).thenReturn(false);
        return subject;
    }
}
