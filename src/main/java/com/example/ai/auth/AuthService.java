package com.example.ai.auth;

import com.example.ai.audit.AuditService;
import com.example.ai.auth.dto.LoginRequest;
import com.example.ai.auth.dto.LoginResponse;
import com.example.ai.auth.dto.RegisterRequest;
import com.example.ai.auth.dto.UserView;
import com.example.ai.common.exception.BizException;
import com.example.ai.common.ratelimit.RateLimitService;
import com.example.ai.common.security.AuthPrincipal;
import com.example.ai.common.security.JwtService;
import com.example.ai.common.security.SecurityUtils;
import com.example.ai.common.security.UserRole;
import com.example.ai.common.util.IpUtils;
import com.example.ai.common.util.SensitiveMasker;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

@Service
public class AuthService {

    private final UserMapper userMapper;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final AuditService auditService;
    private final RateLimitService rateLimitService;

    public AuthService(UserMapper userMapper, PasswordEncoder passwordEncoder, JwtService jwtService,
                       AuditService auditService, RateLimitService rateLimitService) {
        this.userMapper = userMapper;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.auditService = auditService;
        this.rateLimitService = rateLimitService;
    }

    @Transactional
    public UserView register(RegisterRequest request) {
        String username = request.username().trim();
        if (userMapper.findByUsername(username) != null) {
            throw BizException.conflict("用户名已存在");
        }
        LocalDateTime now = LocalDateTime.now();
        UserAccount user = UserAccount.builder()
                .username(username)
                .passwordHash(passwordEncoder.encode(request.password()))
                .displayName(request.displayName() == null || request.displayName().isBlank()
                        ? username : request.displayName().trim())
                .phone(blankToNull(request.phone()))
                .email(blankToNull(request.email()))
                .role(UserRole.CUSTOMER.name())
                .enabled(true)
                .createdAt(now)
                .updatedAt(now)
                .build();
        userMapper.insert(user);
        auditService.logAs(user.getId(), user.getUsername(), user.getRole(), "REGISTER", "USER",
                String.valueOf(user.getId()), "新用户注册（角色 CUSTOMER）", "SUCCESS");
        return toView(user);
    }

    public LoginResponse login(LoginRequest request) {
        String ip = IpUtils.currentIp();
        rateLimitService.checkLogin(ip);
        String username = request.username().trim();
        UserAccount user = userMapper.findByUsername(username);
        if (user == null || !Boolean.TRUE.equals(user.getEnabled())
                || !passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            auditService.logAs(user == null ? null : user.getId(), username, user == null ? null : user.getRole(),
                    "LOGIN", "USER", username, "登录失败：用户名或密码错误或账号已禁用", "FAILURE");
            throw BizException.unauthorized("用户名或密码错误");
        }
        String token = jwtService.generateToken(user.getId(), user.getUsername(), user.getDisplayName(), user.getRole());
        auditService.logAs(user.getId(), user.getUsername(), user.getRole(), "LOGIN", "USER",
                String.valueOf(user.getId()), "登录成功", "SUCCESS");
        return new LoginResponse(token, "Bearer", jwtService.getExpirationSeconds(), toView(user));
    }

    public UserView currentUserView() {
        AuthPrincipal principal = SecurityUtils.currentUser();
        UserAccount user = userMapper.findById(principal.id());
        if (user == null) {
            throw BizException.unauthorized("用户不存在");
        }
        return toView(user);
    }

    public UserView toView(UserAccount user) {
        return new UserView(user.getId(), user.getUsername(), user.getDisplayName(), user.getRole(),
                SensitiveMasker.maskPhone(user.getPhone()), SensitiveMasker.maskEmail(user.getEmail()),
                Boolean.TRUE.equals(user.getEnabled()));
    }

    private String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
