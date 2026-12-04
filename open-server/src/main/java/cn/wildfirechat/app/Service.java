package cn.wildfirechat.app;


import cn.wildfirechat.app.pojo.PojoApplicationEntity;
import cn.wildfirechat.pojos.InputCreateDevice;
import org.springframework.web.multipart.MultipartFile;

import javax.servlet.http.HttpServletResponse;
import java.util.List;

public interface Service {
    RestResult login(HttpServletResponse response, String account, String password);
    RestResult clientLogin(HttpServletResponse response, String appId, int appType, String authcode);
    RestResult updatePassword(String oldPassword, String newPassword);
    RestResult getAccount();
    RestResult createApplication(PojoApplicationEntity pojoApplicationEntity) throws Exception;
    RestResult updateApplication(PojoApplicationEntity pojoApplicationEntity) throws Exception;
    RestResult deleteApplication(String targetId) throws Exception;
    RestResult uploadMedia(MultipartFile file) throws Exception;
    RestResult getApplication(String targetId);
    RestResult listApplication(int type);
    RestResult listGlobalApplication();
    RestResult favApplication(String targetId);
    RestResult unfavApplication(String targetId);
    RestResult getFavApplications();

    // ------------------------- 多公司支持（应用分配） -------------------------

    /** 公司列表（来自组织架构服务的只读数据源） */
    RestResult listCompanies();

    /** 查询某个应用已分配的公司 */
    RestResult getApplicationCompanies(String targetId);

    /** 设置某个应用的可见公司；companyIds 为空表示不再分配给任何公司（配置了组织库时客户端不可见） */
    RestResult assignApplicationCompanies(String targetId, List<Integer> companyIds);

    // ------------------------- 公司维度：关联应用管理 -------------------------

    /** 给某家公司批量关联应用（已关联的忽略，只处理应用类型 type 0/3） */
    RestResult addCompanyApplications(int companyId, List<String> targetIds);

    /** 移除某家公司与某个应用的关联 */
    RestResult removeCompanyApplication(int companyId, String targetId);
}
