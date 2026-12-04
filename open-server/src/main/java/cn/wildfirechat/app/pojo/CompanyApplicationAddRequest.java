package cn.wildfirechat.app.pojo;

import java.util.List;

/**
 * 公司维度「添加关联应用」请求：把若干应用关联到某家公司。
 */
public class CompanyApplicationAddRequest {
    public int companyId;
    public List<String> targetIds;
}
