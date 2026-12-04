package cn.wildfirechat.app.pojo;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;

public class PojoApplicationEntity {
    public String targetId;
    public String secret;
    public String name;
    public String description;
    public String portraitUrl;
    // 应用时有效
    public String mobileUrl;
    // 应用时有效
    public String desktopUrl;
    public String serverUrl;
    // 应用时，表示是否是全局应用；频道是，表示是否是广播号
    public boolean global;
    // 0， 创建应用；1，创建频道；2，创建机器人
    public int type;
    public long updateDt;
    public long createDt;
    /**
     * 已分配可见的公司 id 列表（仅管理后台、且配置了组织架构服务数据源时返回）。
     * 空列表表示未分配（客户端不可见）；null 表示该字段不返回（未启用多公司能力，保持旧响应结构）。
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public List<Integer> companyIds;
}
