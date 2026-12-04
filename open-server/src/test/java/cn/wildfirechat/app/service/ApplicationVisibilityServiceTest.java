package cn.wildfirechat.app.service;

import cn.wildfirechat.app.jpa.ApplicationCompany;
import cn.wildfirechat.app.jpa.ApplicationCompanyRepository;
import cn.wildfirechat.app.jpa.ApplicationEntity;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 应用可见性规则（多公司支持）单元测试。
 *
 * <p>覆盖：全局应用、未启用组织架构数据源、未分配、已分配、匿名用户、批量过滤。</p>
 */
public class ApplicationVisibilityServiceTest {

    private ApplicationCompanyRepository applicationCompanyRepository;
    private CompanyService companyService;
    private ApplicationVisibilityService visibilityService;

    @BeforeEach
    public void setUp() {
        applicationCompanyRepository = mock(ApplicationCompanyRepository.class);
        companyService = mock(CompanyService.class);
        visibilityService = new ApplicationVisibilityService(applicationCompanyRepository, companyService);
    }

    private ApplicationEntity application(String targetId, boolean global) {
        ApplicationEntity entity = new ApplicationEntity();
        entity.setTargetId(targetId);
        entity.setGlobal(global);
        return entity;
    }

    @Test
    public void globalApplicationStillFollowsCompanyAssignment() {
        when(companyService.isEnabled()).thenReturn(true);
        ApplicationEntity app = application("app-global", true);
        // 全局应用同样要按分配关系判定可见性（global 只表示“分配到的公司内全员可见”）
        assertFalse(visibilityService.isVisible(app, null, Collections.singletonList(1)));
        when(companyService.getActiveCompanyIds("user-in-company-1")).thenReturn(Collections.singletonList(1));
        when(companyService.getActiveCompanyIds("user-in-company-2")).thenReturn(Collections.singletonList(2));
        assertTrue(visibilityService.isVisible(app, "user-in-company-1", Collections.singletonList(1)));
        assertFalse(visibilityService.isVisible(app, "user-in-company-2", Collections.singletonList(1)));
    }

    @Test
    public void unassignedGlobalApplicationInvisibleWhenOrgDatasourceEnabled() {
        when(companyService.isEnabled()).thenReturn(true);
        ApplicationEntity app = application("app-global", true);
        when(applicationCompanyRepository.findByApplicationId("app-global")).thenReturn(Collections.emptyList());
        // 配置了组织架构数据源后，未分配的全局应用同样对所有客户端不可见（需先分配公司）
        assertFalse(visibilityService.isVisible(app, null));
        assertFalse(visibilityService.isVisible(app, "user-a"));
    }

    @Test
    public void whenOrgDatasourceDisabledAllApplicationsVisible() {
        when(companyService.isEnabled()).thenReturn(false);
        ApplicationEntity app = application("app-1", false);
        when(applicationCompanyRepository.findByApplicationId("app-1"))
                .thenReturn(Collections.singletonList(new ApplicationCompany("app-1", 1)));
        // 未接组织架构服务数据源时不做公司区分，保持升级前行为
        assertTrue(visibilityService.isVisible(app, null));
        assertTrue(visibilityService.isVisible(app, "user-a"));
    }

    @Test
    public void unassignedApplicationInvisibleWhenOrgDatasourceEnabled() {
        when(companyService.isEnabled()).thenReturn(true);
        ApplicationEntity app = application("app-1", false);
        when(applicationCompanyRepository.findByApplicationId("app-1")).thenReturn(Collections.emptyList());
        // 配置了组织架构数据源但应用未分配公司：所有客户端都不可见
        assertFalse(visibilityService.isVisible(app, null));
        assertFalse(visibilityService.isVisible(app, "user-a"));
    }

    @Test
    public void assignedApplicationOnlyVisibleToMemberCompany() {
        when(companyService.isEnabled()).thenReturn(true);
        ApplicationEntity app = application("app-1", false);
        List<ApplicationCompany> assignments = Arrays.asList(
                new ApplicationCompany("app-1", 1),
                new ApplicationCompany("app-1", 2));
        when(applicationCompanyRepository.findByApplicationId("app-1")).thenReturn(assignments);
        when(companyService.getActiveCompanyIds("user-in-company-2"))
                .thenReturn(Collections.singletonList(2));
        when(companyService.getActiveCompanyIds("user-in-company-3"))
                .thenReturn(Collections.singletonList(3));
        when(companyService.getActiveCompanyIds("user-without-company"))
                .thenReturn(Collections.emptyList());

        assertTrue(visibilityService.isVisible(app, "user-in-company-2"));
        assertFalse(visibilityService.isVisible(app, "user-in-company-3"));
        assertFalse(visibilityService.isVisible(app, "user-without-company"));
        // 匿名用户无法确定公司，已分配应用不可见
        assertFalse(visibilityService.isVisible(app, null));
    }

    @Test
    public void filterVisibleKeepsOrderAndDropsInvisibleApplications() {
        when(companyService.isEnabled()).thenReturn(true);
        when(applicationCompanyRepository.findAllAssignments()).thenReturn(Arrays.asList(
                new ApplicationCompany("assigned-to-1", 1),
                new ApplicationCompany("assigned-to-2", 2),
                new ApplicationCompany("global-assigned-to-1", 1)));
        when(companyService.getActiveCompanyIds("user-in-company-2"))
                .thenReturn(Collections.singletonList(2));

        ApplicationEntity unassigned = application("unassigned", false);
        ApplicationEntity assignedTo1 = application("assigned-to-1", false);
        ApplicationEntity assignedTo2 = application("assigned-to-2", false);
        ApplicationEntity globalAssignedTo1 = application("global-assigned-to-1", true);

        List<ApplicationEntity> visible = visibilityService.filterVisible(
                Arrays.asList(unassigned, assignedTo1, assignedTo2, globalAssignedTo1), "user-in-company-2");

        // 只有分配给用户所在公司的应用可见；未分配、分配给其它公司的应用都不可见；顺序保持
        assertEquals(1, visible.size());
        assertEquals("assigned-to-2", visible.get(0).getTargetId());
    }
}
