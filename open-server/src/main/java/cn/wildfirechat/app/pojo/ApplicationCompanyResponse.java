package cn.wildfirechat.app.pojo;

import java.util.ArrayList;
import java.util.List;

/**
 * 应用分配详情：某个应用当前被分配给了哪些公司。
 */
public class ApplicationCompanyResponse {
    public String targetId;
    /** 是否全局应用；全局应用对所有公司可见，分配设置不生效 */
    public boolean global;
    /** 已分配的公司 id；为空表示未分配（所有公司可见） */
    public List<Integer> companyIds = new ArrayList<>();
}
