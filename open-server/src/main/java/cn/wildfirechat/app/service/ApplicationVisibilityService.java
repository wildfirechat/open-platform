package cn.wildfirechat.app.service;

import cn.wildfirechat.app.jpa.ApplicationCompany;
import cn.wildfirechat.app.jpa.ApplicationCompanyRepository;
import cn.wildfirechat.app.jpa.ApplicationEntity;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 应用可见性判定（多公司支持的核心规则）。
 *
 * <p>规则（与管理后台「应用分配」语义一致）：
 * <ol>
 *   <li>未配置组织架构服务数据源：不做公司区分，所有应用可见（保持升级前行为）；</li>
 *   <li>配置了组织架构服务数据源、但应用未分配公司（关系表无记录）：
 *       <b>所有客户端都不可见</b>（管理后台仍能看到，需先给应用分配公司）；</li>
 *   <li>已分配公司：只有「当前用户在职的公司」与分配公司有交集时可见；匿名用户不可见。</li>
 * </ol>
 *
 * <p>注意：{@code global}（全局应用）<b>不参与可见性判定</b>。它只表示「在分配到的公司范围内，
 * 全员可见」——客户端会把它展示在「全员」区，而不是「我的」区。全局应用同样要分配给公司，
 * 分配多家公司时，每家公司都会在各自的全员区看到它。</p>
 */
@Service
public class ApplicationVisibilityService {

    private final ApplicationCompanyRepository applicationCompanyRepository;
    private final CompanyService companyService;

    @Autowired
    public ApplicationVisibilityService(ApplicationCompanyRepository applicationCompanyRepository,
                                        CompanyService companyService) {
        this.applicationCompanyRepository = applicationCompanyRepository;
        this.companyService = companyService;
    }

    /** 是否启用了「按公司区分应用」能力（取决于第二个数据源是否配置） */
    public boolean isCompanyScopeEnabled() {
        return companyService.isEnabled();
    }

    /**
     * 判断应用对某个用户是否可见。
     *
     * @param application 应用实体
     * @param userId      当前用户 id；匿名/管理后台场景传 null
     */
    public boolean isVisible(ApplicationEntity application, String userId) {
        return isVisible(application, userId, loadAssignedCompanyIds(application.getTargetId()));
    }

    /**
     * 判断应用对某个用户是否可见（已提前批量加载好分配关系时使用，避免逐条查询）。
     */
    public boolean isVisible(ApplicationEntity application, String userId, List<Integer> assignedCompanyIds) {
        // 未接组织架构服务数据源：不区分公司，保持旧行为
        if (!isCompanyScopeEnabled()) {
            return true;
        }
        // 配置了组织架构数据源但未分配：所有客户端都不可见（管理后台仍可见，需先分配公司）
        if (assignedCompanyIds == null || assignedCompanyIds.isEmpty()) {
            return false;
        }
        // 已分配但无法确定用户公司（未登录）：保守判定为不可见
        if (userId == null || userId.isEmpty()) {
            return false;
        }
        List<Integer> userCompanyIds = companyService.getActiveCompanyIds(userId);
        for (Integer companyId : userCompanyIds) {
            if (companyId != null && assignedCompanyIds.contains(companyId)) {
                return true;
            }
        }
        return false;
    }

    /** 读取某个应用已分配的公司 id 列表；未分配返回空列表 */
    public List<Integer> loadAssignedCompanyIds(String applicationId) {
        if (applicationId == null || applicationId.isEmpty()) {
            return Collections.emptyList();
        }
        List<ApplicationCompany> assignments = applicationCompanyRepository.findByApplicationId(applicationId);
        if (assignments == null || assignments.isEmpty()) {
            return Collections.emptyList();
        }
        List<Integer> companyIds = new ArrayList<>(assignments.size());
        for (ApplicationCompany assignment : assignments) {
            companyIds.add(assignment.companyId);
        }
        return companyIds;
    }

    /**
     * 批量加载分配关系，返回 applicationId -> companyIds 映射。
     * 列表接口一次查询即可，避免 N+1。
     */
    public Map<String, List<Integer>> loadAssignments(Set<String> applicationIds) {
        Map<String, List<Integer>> result = new HashMap<>();
        if (applicationIds == null || applicationIds.isEmpty()) {
            return result;
        }
        List<ApplicationCompany> assignments = applicationCompanyRepository.findAllAssignments();
        if (assignments == null || assignments.isEmpty()) {
            return result;
        }
        for (ApplicationCompany assignment : assignments) {
            // 只保留本次需要判定的应用，避免把整张关系表带进响应
            if (!applicationIds.contains(assignment.applicationId)) {
                continue;
            }
            List<Integer> companyIds = result.get(assignment.applicationId);
            if (companyIds == null) {
                companyIds = new ArrayList<>();
                result.put(assignment.applicationId, companyIds);
            }
            companyIds.add(assignment.companyId);
        }
        return result;
    }

    /** 从应用列表中筛出对当前用户可见的应用（保持原有顺序） */
    public List<ApplicationEntity> filterVisible(List<ApplicationEntity> applications, String userId) {
        List<ApplicationEntity> visible = new ArrayList<>();
        if (applications == null || applications.isEmpty()) {
            return visible;
        }
        Set<String> applicationIds = new HashSet<>();
        for (ApplicationEntity application : applications) {
            if (application.getTargetId() != null) {
                applicationIds.add(application.getTargetId());
            }
        }
        Map<String, List<Integer>> assignmentMap = loadAssignments(applicationIds);
        for (ApplicationEntity application : applications) {
            List<Integer> assigned = assignmentMap.get(application.getTargetId());
            if (isVisible(application, userId, assigned == null ? Collections.emptyList() : assigned)) {
                visible.add(application);
            }
        }
        return visible;
    }
}
