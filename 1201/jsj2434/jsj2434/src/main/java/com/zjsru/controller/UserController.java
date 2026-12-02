package com.zjsru.controller;

import com.zjsru.domain.Users;
import com.zjsru.service.UserService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.ModelAndView;

import java.util.List;

/**
 * 用户相关路由。登录与注销由 Spring Security 接管：
 * POST /login 走 formLogin，/logout 走 LogoutFilter，这里只保留页面与查询入口。
 */
@Controller
public class UserController {
    @Autowired
    UserService userService;

    //请求主页
    @RequestMapping("/")
    public String index() {
        return "index";
    }

    //请求登录页（旧地址保留兼容）
    @RequestMapping("/toLogin")
    public String toLogin() {
        return "login";
    }

    //登录页：把 ?error / ?logout 翻译成页面提示，而不是只改 URL
    @RequestMapping("/login")
    public String login(@RequestParam(value = "error", required = false) String error,
                       @RequestParam(value = "logout", required = false) String logout,
                       org.springframework.ui.Model model) {
        if (error != null) {
            model.addAttribute("message", "用户名或密码错误");
        }
        if (logout != null) {
            model.addAttribute("message", "已安全退出，请重新登录");
        }
        return "login";
    }

    //主页面，携带用户信息
    @RequestMapping("/toMain")
    public ModelAndView toMain(Users user, ModelAndView modelAndView) {
        modelAndView.setViewName("main");
        modelAndView.addObject("username", user.getUsername());
        return modelAndView;
    }

    //测试Restful风格
    @RequestMapping(value = "/test/{name}/{password}", method = RequestMethod.GET)
    public ModelAndView test(@PathVariable String password, @PathVariable("name") String username, ModelAndView modelAndView) {
        modelAndView.addObject("username", username);
        modelAndView.addObject("password", password);
        modelAndView.setViewName("main");
        return modelAndView;
    }

    //查询所有用户
    @RequestMapping("/selectAllUsers")
    public ModelAndView selectAllUsers(ModelAndView modelAndView) {
        List<Users> usersList = userService.selectAllUsers();
        modelAndView.setViewName("main");
        modelAndView.addObject("usersList", usersList);
        return modelAndView;
    }

    @GetMapping("/queryUserById/{id}")
    @ResponseBody
    public Users queryUserById(@PathVariable int id) {
        return userService.queryUserById(id);
    }

    //根据用户名和密码查询用户信息（课程演示接口，明文路径传参）
    @GetMapping("/queryUserByNameAndPassword/{username}/{password}")
    @ResponseBody
    public Users queryUserByNameAndPassword(@PathVariable("username") String username, @PathVariable("password") String password) {
        return userService.queryUserByNameAndPassword(username, password);
    }
}
