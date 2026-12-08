package ${project.packageName}.auth;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;

/** MyBatis-Plus mapper for login accounts. Replace with the project's own user store if one exists. */
@Mapper
public interface SaTokenAccountRepository extends BaseMapper<SaTokenAccount> {}