package cn.wildfirechat.app.pojo;

import java.util.ArrayList;
import java.util.List;

/**
 * 公司列表响应。
 *
 * <p>{@code enabled = false} 表示本服务没有配置组织架构服务数据源，
 * 此时无法按公司分配应用，所有应用对所有公司可见。</p>
 */
public class CompanyListResponse {
    public boolean enabled;
    public List<CompanyPojo> companies = new ArrayList<>();
}
