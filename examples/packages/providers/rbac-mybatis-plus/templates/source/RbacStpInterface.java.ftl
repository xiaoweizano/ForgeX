package ${project.packageName}.rbac;

import cn.dev33.satoken.stp.StpInterface;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;

/** Supplies Sa-Token with the roles and permissions of the currently logged-in account. */
@Component
public class RbacStpInterface implements StpInterface {

    private final RbacService rbac;

    public RbacStpInterface(RbacService rbac) {
        this.rbac = rbac;
    }

    @Override
    public List<String> getPermissionList(Object loginId, String loginType) {
        return new ArrayList<>(rbac.permissionsOf(String.valueOf(loginId)));
    }

    @Override
    public List<String> getRoleList(Object loginId, String loginType) {
        return new ArrayList<>(rbac.rolesOf(String.valueOf(loginId)));
    }
}