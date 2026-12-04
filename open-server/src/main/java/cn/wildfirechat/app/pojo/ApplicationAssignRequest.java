package cn.wildfirechat.app.pojo;

import java.util.List;

/**
 * 应用分配请求：给某个应用设置可见公司。
 *
 * <p>{@code companyIds} 为 null 表示不修改；为空列表表示「取消分配」，
 * 取消后应用对所有公司可见（与「未分配」是同一状态）。</p>
 */
public class ApplicationAssignRequest {
    public String targetId;
    public List<Integer> companyIds;
}
