package kr.teamagent.chatpolicy.web;

import java.util.HashMap;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.servlet.ModelAndView;

import kr.teamagent.common.permission.RequirePermission;
import kr.teamagent.common.web.BaseController;
import kr.teamagent.chatpolicy.service.ChatPolicyVO;
import kr.teamagent.chatpolicy.service.impl.ChatPolicyServiceImpl;

@Controller
@RequestMapping("/chat-policy")
public class ChatPolicyController extends BaseController {

    @Autowired
    private ChatPolicyServiceImpl chatPolicyService;

    /**
     * 금지어/필터링 데이터 조회
     * @return { data: { inputBanWords: BanWordVO[], outputBanWords: BanWordVO[] } }
     * @throws Exception
     */
    @RequirePermission(menu = "/chat-policy", type = RequirePermission.Type.READ)
    @RequestMapping(value = "/filter/data.do")
    @ResponseBody
    public ModelAndView filterData() throws Exception {
        HashMap<String, Object> resultMap = new HashMap<>();
        resultMap.put("data", chatPolicyService.selectFilterData());
        return new ModelAndView("jsonView", resultMap);
    }

    /**
     * 금지어/필터링 저장
     * @param searchVO { inputBanWords: BanWordVO[], outputBanWords: BanWordVO[], policies: PolicyVO[] }
     * @return { data: PromptVO }
     * @throws Exception
     */
    @RequirePermission(menu = "/chat-policy", type = RequirePermission.Type.FUNC)
    @RequestMapping(value = "/filter/save.do", method = RequestMethod.POST)
    @ResponseBody
    public ModelAndView filterSave(@RequestBody ChatPolicyVO.FilterSaveVO searchVO) throws Exception {
        chatPolicyService.saveFilterData(searchVO);
        HashMap<String, Object> resultMap = new HashMap<>();
        resultMap.put("data", chatPolicyService.selectFilterData());
        return new ModelAndView("jsonView", resultMap);
    }

    /**
     * 토큰 제한 설정 조회
     * @return { data: TokenLmtVO }
     * @throws Exception
     */
    @RequirePermission(menu = "/chat-policy", type = RequirePermission.Type.READ)
    @RequestMapping(value = "/limit/data.do")
    @ResponseBody
    public ModelAndView limitData() throws Exception {
        HashMap<String, Object> resultMap = new HashMap<>();
        resultMap.put("data", chatPolicyService.selectTokenLmt());
        return new ModelAndView("jsonView", resultMap);
    }

    /**
     * 토큰 제한 설정 저장
     * @param tokenLmtVO TokenLmtVO
     * @return { data: TokenLmtVO }
     * @throws Exception
     */
    @RequirePermission(menu = "/chat-policy", type = RequirePermission.Type.FUNC)
    @RequestMapping(value = "/limit/save.do", method = RequestMethod.POST)
    @ResponseBody
    public ModelAndView limitSave(@RequestBody ChatPolicyVO.TokenLmtVO tokenLmtVO) throws Exception {
        HashMap<String, Object> resultMap = new HashMap<>();
        resultMap.put("data", chatPolicyService.saveTokenLmt(tokenLmtVO));
        return new ModelAndView("jsonView", resultMap);
    }
}
