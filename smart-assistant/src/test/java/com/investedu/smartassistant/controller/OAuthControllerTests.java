package com.investedu.smartassistant.controller;

import com.investedu.smartassistant.entity.User;
import com.investedu.smartassistant.service.*;
import com.investedu.smartassistant.util.JwtUtil;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.util.UriComponentsBuilder;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class OAuthControllerTests {
    private MockMvc mvc;
    private UserService users;
    private WechatService wechat;
    private JwtUtil jwt;
    private MockRestServiceServer githubServer;

    @BeforeEach
    void setup() {
        users = mock(UserService.class);
        wechat = mock(WechatService.class);
        jwt = mock(JwtUtil.class);
        OAuthStateService states = new OAuthStateService();
        OAuthLoginService login = new OAuthLoginService(jwt, "https://frontend.example/app/");
        GithubOAuthController github = new GithubOAuthController(users, states, login);
        ReflectionTestUtils.setField(github, "clientId", "test-client");
        ReflectionTestUtils.setField(github, "clientSecret", "test-secret");
        ReflectionTestUtils.setField(github, "redirectUri", "https://api.example/api/oauth/github/callback");
        githubServer = MockRestServiceServer.bindTo((RestTemplate)
                ReflectionTestUtils.getField(github, "restTemplate")).build();
        when(wechat.getAuthUrl(anyString())).thenAnswer(invocation ->
                "https://open.weixin.qq.com/connect/qrconnect?state=" + invocation.getArgument(0));
        mvc = MockMvcBuilders.standaloneSetup(github, new WechatController(wechat, users, states, login)).build();
    }

    @Test
    void callbackWithoutBrowserStateIsRejectedBeforeAnyProviderCall() throws Exception {
        mvc.perform(get("/api/oauth/github/callback").param("code", "code").param("state", "wrong"))
                .andExpect(status().isFound())
                .andExpect(redirectedUrl("https://frontend.example/app/auth/login?error=invalid_oauth_state"));
        mvc.perform(get("/api/wechat/callback").param("code", "code").param("state", "wrong"))
                .andExpect(status().isFound());
        verifyNoInteractions(users, jwt);
        verify(wechat, never()).getOpenid(anyString());
    }

    @Test
    void githubRoundTripParsesJsonTokenEncodesNicknameAndRejectsReplay() throws Exception {
        MvcResult start = mvc.perform(get("/api/oauth/github/login-url")).andReturn();
        String state = state(start);
        assertNotNull(state);
        MockHttpSession session = (MockHttpSession) start.getRequest().getSession(false);
        githubServer.expect(requestTo("https://github.com/login/oauth/access_token"))
                .andRespond(withSuccess("{\"access_token\":\"provider-token\"}", MediaType.APPLICATION_JSON));
        githubServer.expect(requestTo("https://api.github.com/user"))
                .andRespond(withSuccess("{\"id\":123,\"login\":\"tester\"}", MediaType.APPLICATION_JSON));
        User user = user();
        when(users.findOrCreateByGithubId(123L, "tester")).thenReturn(user);
        when(jwt.generateToken(user.getId(), user.getUsername())).thenReturn("signed-token");

        MvcResult result = mvc.perform(get("/api/oauth/github/callback").session(session)
                        .param("state", state).param("code", "code"))
                .andExpect(status().isFound()).andReturn();
        String location = result.getResponse().getHeader("Location");
        assertTrue(location.startsWith("https://frontend.example/app/auth/login?"));
        assertTrue(location.contains("token=signed-token"));
        assertTrue(location.contains("%26"));
        assertTrue(location.contains("%2B"));
        assertTrue(location.contains("state=" + state));
        assertEquals("no-store", result.getResponse().getHeader("Cache-Control"));
        mvc.perform(get("/api/oauth/github/callback").session(session).param("state", state).param("code", "code"))
                .andExpect(redirectedUrl("https://frontend.example/app/auth/login?error=invalid_oauth_state"));
        verify(users, times(1)).findOrCreateByGithubId(123L, "tester");
        githubServer.verify();
    }

    @Test
    void wechatUsesSameLoginRouteAndDisabledUsersReceiveNoToken() throws Exception {
        MvcResult start = mvc.perform(get("/api/wechat/auth-url")).andReturn();
        when(wechat.getOpenid("code")).thenReturn("openid");
        User user = user();
        user.setStatus(0);
        when(users.findOrCreateByOpenid("openid")).thenReturn(user);
        mvc.perform(get("/api/wechat/callback").session((MockHttpSession) start.getRequest().getSession(false))
                        .param("state", state(start)).param("code", "code"))
                .andExpect(redirectedUrl("https://frontend.example/app/auth/login?error=account_disabled"));
        verifyNoInteractions(jwt);
    }

    private String state(MvcResult result) throws Exception {
        return UriComponentsBuilder.fromUriString(result.getResponse().getContentAsString())
                .build().getQueryParams().getFirst("state");
    }

    private User user() {
        User user = new User();
        user.setId(73L);
        user.setUsername("gh_tester");
        user.setNickname("张 三&甲+乙");
        user.setRole("USER");
        user.setStatus(1);
        return user;
    }
}
