package kr.teamagent.chat.web;

import java.nio.charset.StandardCharsets;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import javax.servlet.http.HttpServletResponse;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.servlet.ModelAndView;

import kr.teamagent.chat.service.ChatbotVO;
import kr.teamagent.chat.service.impl.ChatbotServiceImpl;
import kr.teamagent.common.util.SessionUtil;
import kr.teamagent.common.web.BaseController;

@Controller
@RequestMapping("/")
public class ChatbotController extends BaseController {

    private static final Logger log = LoggerFactory.getLogger(ChatbotController.class);

    @Autowired
    private ChatbotServiceImpl chatbotService;

    /**
     * 채팅 에이전트 목록 조회
     * @param searchVO
     * @return
     * @throws Exception
     */
    @RequestMapping(value="/ai/chatbot/selectAgentListForChat.do")
    @ResponseBody
    public ModelAndView selectAgentListForChat(ChatbotVO searchVO)throws Exception {
        HashMap<String, Object> resultMap = new HashMap<>();
        resultMap.put("agentList", chatbotService.selectAgentListForChat(searchVO));
        return new ModelAndView("jsonView", resultMap);
    }

    /**
     * 모델 목록 조회
     * @param searchVO
     * @return
     * @throws Exception
     */
    @RequestMapping(value="/ai/chatbot/selectModelList.do")
    @ResponseBody
    public ModelAndView selectModelList(ChatbotVO searchVO)throws Exception {
        HashMap<String, Object> resultMap = new HashMap<>();

        searchVO.setUserId(SessionUtil.getUserId());
        resultMap.put("modelList", chatbotService.selectModelList(searchVO));
        return new ModelAndView("jsonView", resultMap);
    }

    /**
     * RAG 데이터 목록 조회
     * @param searchVO
     * @return
     * @throws Exception
     */
    @RequestMapping(value="/ai/chatbot/selectRagDsList.do")
    @ResponseBody
    public ModelAndView selectRagDsList(ChatbotVO searchVO)throws Exception {
        HashMap<String, Object> resultMap = new HashMap<>();
        resultMap.put("subOptionList", chatbotService.selectRagDsList(searchVO));
        return new ModelAndView("jsonView", resultMap);
    }

    /**
     * 데이터마트 조회
     * @param searchVO
     * @return
     * @throws Exception
     */
    @RequestMapping(value="/ai/chatbot/selectDmList.do")
    @ResponseBody
    public ModelAndView selectDmList(ChatbotVO searchVO)throws Exception {
        HashMap<String, Object> resultMap = new HashMap<>();
        resultMap.put("subOptionList", chatbotService.selectDmList(searchVO));
        return new ModelAndView("jsonView", resultMap);
    }

    /**
     * CHAT 대화방 등록
     * @param searchVO
     * @return
     * @throws Exception
     */
    @RequestMapping(value="/ai/chatbot/createChatRoom.do")
    @ResponseBody
    public ModelAndView createChatRoom(@RequestBody ChatbotVO searchVO) throws Exception {
        HashMap<String, Object> resultMap = new HashMap<>();
        searchVO.setUserId(SessionUtil.getUserId());
        try {
            resultMap.put("data", chatbotService.createChatRoom(searchVO));
        } catch (IllegalArgumentException e) {
            resultMap.put("successYn", false);
            resultMap.put("returnMsg", e.getMessage());
        }
        return new ModelAndView("jsonView", resultMap);
    }

    /**
     * CHAT 전송 전 모델 사용 권한·사용 한도(사용자·조직·모델)·입력 필터(개인정보·금지어) 검사
     * @param searchVO content, modelId
     * @return successYn(false면 returnMsg 안내)
     * @throws Exception
     */
    @RequestMapping(value="/ai/chatbot/checkInput.do")
    @ResponseBody
    public ModelAndView checkInput(@RequestBody ChatbotVO searchVO) throws Exception {
        HashMap<String, Object> resultMap = new HashMap<>();
        String blockMsg = chatbotService.selectSendBlockMsg(SessionUtil.getUserId(), searchVO.getContent(), searchVO.getModelId());
        resultMap.put("successYn", blockMsg == null);
        if (blockMsg != null) {
            resultMap.put("returnMsg", blockMsg);
        }
        return new ModelAndView("jsonView", resultMap);
    }

    
    @RequestMapping(value="/ai/chatbot/selectChatRoomList.do")
    @ResponseBody
    public ModelAndView selectChatRoomList(ChatbotVO searchVO) throws Exception {
        HashMap<String, Object> resultMap = new HashMap<>();
        resultMap.put("list", chatbotService.selectChatRoomList(searchVO));
        resultMap.put("agtFilterList", chatbotService.selectAgtFilterList());
        return new ModelAndView("jsonView", resultMap);
    }

    /**
     * CHAT 대화방 로그 목록 조회
     * @param searchVO
     * @return
     * @throws Exception
     */
    @RequestMapping(value = "/ai/chatbot/selectChatLogList.do")
    @ResponseBody
    public ModelAndView selectChatLogList(ChatbotVO searchVO) throws Exception {
        HashMap<String, Object> resultMap = new HashMap<>();
        resultMap.put("list", chatbotService.selectChatLogList(searchVO));
        return new ModelAndView("jsonView", resultMap);
    }

    @RequestMapping(value = "/ai/chatbot/selectChatDocList.do")
    @ResponseBody
    public ModelAndView selectChatDocList(ChatbotVO searchVO) throws Exception {
        HashMap<String, Object> resultMap = new HashMap<>();
        resultMap.put("list", chatbotService.selectChatDocList(searchVO));
        return new ModelAndView("jsonView", resultMap);
    }

    @RequestMapping(value = "/ai/chatbot/selectTableDataList.do")
    @ResponseBody
    public ModelAndView selectTableDataList(ChatbotVO searchVO) throws Exception {
        HashMap<String, Object> resultMap = new HashMap<>();
        // TODO 추후 시연 완료 후 삭제
        resultMap.put("statList", chatbotService.selectStatList(searchVO));
        resultMap.put("statDetailList", chatbotService.selectStatDetailList(searchVO));
        return new ModelAndView("jsonView", resultMap);
    }

    @RequestMapping("/ai/chatbot/saveSatisYn.do")
    public @ResponseBody Map<String, Object> saveSatisYn(@RequestBody ChatbotVO dataVO, BindingResult bindingResult) throws Exception {
        Map<String, Object> resultMap = new HashMap<>();

        try {
            // 유효성 검사
            if (bindingResult.hasErrors()) {
                resultMap.put("successYn", false);
                resultMap.put("returnMsg", "요청사항을 실패하였습니다.");
                return resultMap;
            }

            resultMap = chatbotService.saveSatisYn(dataVO);

        } catch (Exception e) {
            resultMap.put("successYn", false);
            resultMap.put("returnMsg", "요청사항을 실패하였습니다. (" + e.getMessage() + ")");
        }

        return resultMap;
    }

    @RequestMapping("/ai/chatbot/saveKnowledge.do")
    public @ResponseBody Map<String, Object> saveKnowledge(@RequestBody ChatbotVO dataVO, BindingResult bindingResult) throws Exception {
        Map<String, Object> resultMap = new HashMap<>();

        try {
            if (bindingResult.hasErrors()) {
                resultMap.put("successYn", false);
                resultMap.put("returnMsg", "요청사항을 실패하였습니다.");
                return resultMap;
            }

            dataVO.setUserId(SessionUtil.getUserId());
            resultMap = chatbotService.saveKnowledge(dataVO);

        } catch (Exception e) {
            resultMap.put("successYn", false);
            resultMap.put("returnMsg", "요청사항을 실패하였습니다. (" + e.getMessage() + ")");
        }

        return resultMap;
    }

    @RequestMapping("/ai/chatbot/deleteChatRoom.do")
    public @ResponseBody Map<String, Object> deleteChatRoom(@RequestBody ChatbotVO dataVO, BindingResult bindingResult) throws Exception {
        Map<String, Object> resultMap = new HashMap<>();

        try {
            if (bindingResult.hasErrors()) {
                resultMap.put("successYn", false);
                resultMap.put("returnMsg", "요청사항을 실패하였습니다.");
                return resultMap;
            }

            resultMap = chatbotService.deleteChatRoom(dataVO);

        } catch (Exception e) {
            resultMap.put("successYn", false);
            resultMap.put("returnMsg", "요청사항을 실패하였습니다. (" + e.getMessage() + ")");
        }

        return resultMap;
    }

    @RequestMapping("/ai/chatbot/renameChatRoom.do")
    public @ResponseBody Map<String, Object> renameChatRoom(@RequestBody ChatbotVO dataVO, BindingResult bindingResult) throws Exception {
        Map<String, Object> resultMap = new HashMap<>();

        try {
            if (bindingResult.hasErrors()) {
                resultMap.put("successYn", false);
                resultMap.put("returnMsg", "요청사항을 실패하였습니다.");
                return resultMap;
            }

            resultMap = chatbotService.renameChatRoom(dataVO);

        } catch (Exception e) {
            resultMap.put("successYn", false);
            resultMap.put("returnMsg", "요청사항을 실패하였습니다. (" + e.getMessage() + ")");
        }

        return resultMap;
    }

    @RequestMapping("/ai/chatbot/pinChatRoom.do")
    public @ResponseBody Map<String, Object> pinChatRoom(@RequestBody ChatbotVO dataVO, BindingResult bindingResult) throws Exception {
        Map<String, Object> resultMap = new HashMap<>();

        try {
            if (bindingResult.hasErrors()) {
                resultMap.put("successYn", false);
                resultMap.put("returnMsg", "요청사항을 실패하였습니다.");
                return resultMap;
            }

            dataVO.setUserId(SessionUtil.getUserId());
            resultMap = chatbotService.pinChatRoom(dataVO);

        } catch (Exception e) {
            resultMap.put("successYn", false);
            resultMap.put("returnMsg", "요청사항을 실패하였습니다. (" + e.getMessage() + ")");
        }

        return resultMap;
    }

    /**
     * 지식 카테고리 목록 조회
     * @param searchVO
     * @return
     * @throws Exception
     */
    @RequestMapping(value="/ai/chatbot/selectKnowledgeList.do")
    @ResponseBody
    public ModelAndView selectKnowledgeList(ChatbotVO searchVO) throws Exception {
        HashMap<String, Object> resultMap = new HashMap<>();
        resultMap.put("dataList", chatbotService.selectKnowledgeList(searchVO));
        return new ModelAndView("jsonView", resultMap);
    }

    /**
     * 뉴스 관심 카테고리 조회 (TB_USER_INTEREST_NEWS_CATEGORY)
     * @return codeIds, modifyDt
     */
    @RequestMapping(value = "/ai/chatbot/selectUserNewsInterestCategory.do", method = RequestMethod.POST)
    @ResponseBody
    public ModelAndView selectUserNewsInterestCategory(@RequestBody(required = false) ChatbotVO searchVO) throws Exception {
        HashMap<String, Object> resultMap = new HashMap<>(chatbotService.selectUserNewsInterestCategory(
                searchVO == null ? new ChatbotVO() : searchVO));
        return new ModelAndView("jsonView", resultMap);
    }

    /**
     * 뉴스 관심 카테고리 저장 (newsCategoryCodeIdList: ["001","002"])
     */
    @RequestMapping(value = "/ai/chatbot/saveUserNewsInterestCategories.do", method = RequestMethod.POST)
    @ResponseBody
    public ModelAndView saveUserNewsInterestCategories(@RequestBody(required = false) ChatbotVO searchVO) throws Exception {
        HashMap<String, Object> resultMap = new HashMap<>(chatbotService.saveUserNewsInterestCategories(
                searchVO == null ? new ChatbotVO() : searchVO));
        return new ModelAndView("jsonView", resultMap);
    }

    /**
     * 대화방 첨부파일 업로드 여부 사전 확인
     */
    @RequestMapping(value = "/ai/chatbot/checkRoomAttachment.do")
    @ResponseBody
    public ModelAndView checkRoomAttachment(@RequestBody ChatbotVO searchVO) throws Exception {
        HashMap<String, Object> resultMap = new HashMap<>(chatbotService.checkRoomAttachment(searchVO));
        return new ModelAndView("jsonView", resultMap);
    }

    /**
     * 대화방 공유 토큰 발급 (TB_SHARE_TOKEN 저장, 만료 3일, FILE_SHARE_YN 포함)
     */
    @RequestMapping(value = "/ai/chatbot/createShareToken.do")
    @ResponseBody
    public ModelAndView createShareToken(@RequestBody ChatbotVO searchVO) throws Exception {
        HashMap<String, Object> resultMap = new HashMap<>(chatbotService.createShareToken(searchVO));
        return new ModelAndView("jsonView", resultMap);
    }

    /**
     * 대화방 공유 토큰으로 채팅 로그 목록 조회
     * @param searchVO
     * @return
     * @throws Exception
     */
    @RequestMapping(value = "/ai/chatbot/selectSharedChatLogList.do")
    @ResponseBody
    public ModelAndView selectSharedChatLogList(ChatbotVO searchVO) throws Exception {
        HashMap<String, Object> resultMap = new HashMap<>(chatbotService.selectSharedChatLogList(searchVO));
        return new ModelAndView("jsonView", resultMap);
    }

    /**
     * 공유 토큰으로 조회된 대화 로그를, 로그인 사용자가 소유한 신규 대화방( roomId )에 복사
     */
    @RequestMapping(value = "/ai/chatbot/copySharedChatLogsToRoom.do")
    @ResponseBody
    public ModelAndView copySharedChatLogsToRoom(@RequestBody ChatbotVO searchVO) throws Exception {
        HashMap<String, Object> resultMap = new HashMap<>(chatbotService.copySharedChatLogsToRoom(searchVO));
        return new ModelAndView("jsonView", resultMap);
    }

    /**
     * 데이터분석(SVC_TY='S') 질의 품질 진단 — LLM이 평가기준으로 점수·상태·보완을 산정한다.
     * 검증 통과(status=READY, sqlGenerationAllowed=true) 시에만 프론트에서 Text-to-SQL 전송 허용.
     * @param searchVO question, datamartId
     * @return QuestionDiagnosis (status, readinessScore, interpretedIntent, questionPreview, clarificationQuestions, ...)
     */
    @RequestMapping(value = "/ai/chatbot/diagnoseQuestion.do", method = RequestMethod.POST)
    @ResponseBody
    public ModelAndView diagnoseQuestion(@RequestBody ChatbotVO searchVO) throws Exception {
        HashMap<String, Object> resultMap = chatbotService.diagnoseQuestion(searchVO);
        return new ModelAndView("jsonView", resultMap);
    }

    @RequestMapping("/ai/chatbot/saveChatFile.do")
    public @ResponseBody Map<String, Object> saveChatFile(@RequestBody ChatbotVO dataVO, BindingResult bindingResult) throws Exception {
        Map<String, Object> resultMap = new HashMap<>();

        try {
            // 유효성 검사
            if (bindingResult.hasErrors()) {
                resultMap.put("successYn", false);
                resultMap.put("returnMsg", "요청사항을 실패하였습니다.");
                return resultMap;
            }

            resultMap = chatbotService.saveChatFile(dataVO);

        } catch (Exception e) {
            resultMap.put("successYn", false);
            resultMap.put("returnMsg", "요청사항을 실패하였습니다. (" + e.getMessage() + ")");
        }

        return resultMap;
    }

    /**
     * 채팅 첨부 업로드 presigned URL 발급
     */
    @RequestMapping("/ai/chatbot/saveChatFileUploadUrl.do")
    public @ResponseBody Map<String, Object> saveChatFileUploadUrl(@RequestBody ChatbotVO dataVO) {
        return chatbotService.saveChatFileUploadUrl(dataVO);
    }

    /**
     * 채팅 첨부 미리보기 (TB_CHAT_FILE + 대화방 소유자 검증 후 Presigned URL 등 반환)
     */
    /** 공유 채팅방 첨부 미리보기 URL (소유자 사용자 검증 없음 — 공유 페이지 전용) */
    @RequestMapping("/ai/chatbot/viewChatFile_share.do")
    public @ResponseBody Map<String, Object> viewChatFileShare(@RequestBody ChatbotVO dataVO, BindingResult bindingResult) throws Exception {
        Map<String, Object> resultMap = new HashMap<>();

        try {
            if (bindingResult.hasErrors()) {
                resultMap.put("viewType", "DOWNLOAD");
                resultMap.put("reason", "INVALID");
                return resultMap;
            }
            if (dataVO.getChatFileId() == null) {
                resultMap.put("viewType", "DOWNLOAD");
                resultMap.put("reason", "MISSING_CHAT_FILE_ID");
                return resultMap;
            }
            resultMap = chatbotService.viewChatFileShare(dataVO);
        } catch (Exception e) {
            log.error("viewChatFileShare failed", e);
            resultMap.put("viewType", "DOWNLOAD");
            resultMap.put("reason", "ERROR");
        }

        return resultMap;
    }

    @RequestMapping("/ai/chatbot/viewChatFile.do")
    public @ResponseBody Map<String, Object> viewChatFile(@RequestBody ChatbotVO dataVO, BindingResult bindingResult) throws Exception {
        Map<String, Object> resultMap = new HashMap<>();

        try {
            if (bindingResult.hasErrors()) {
                resultMap.put("viewType", "DOWNLOAD");
                resultMap.put("reason", "INVALID");
                return resultMap;
            }
            if (dataVO.getChatFileId() == null) {
                resultMap.put("viewType", "DOWNLOAD");
                resultMap.put("reason", "MISSING_CHAT_FILE_ID");
                return resultMap;
            }
            resultMap = chatbotService.viewChatFile(dataVO);
        } catch (Exception e) {
            log.error("viewChatFile failed", e);
            resultMap.put("viewType", "DOWNLOAD");
            resultMap.put("reason", "ERROR");
        }

        return resultMap;
    }

    /**
     * 번역 결과 텍스트를 .docx/.txt 파일로 변환하여 다운로드 응답한다.
     */
    @RequestMapping("/ai/chatbot/exportTranslationFile.do")
    public void exportTranslationFile(@RequestBody ChatbotVO dataVO, HttpServletResponse response) throws Exception {
        byte[] bytes = chatbotService.exportTranslationFile(dataVO.getContent(), dataVO.getFileType());

        String fileType = "docx".equalsIgnoreCase(dataVO.getFileType()) ? "docx" : "txt";
        String baseName = dataVO.getFileName() != null && !dataVO.getFileName().trim().isEmpty()
                ? dataVO.getFileName().trim()
                : "번역결과";
        String fileName = baseName + "." + fileType;
        String contentType = "docx".equals(fileType)
                ? "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
                : "text/plain; charset=UTF-8";
        String encodedFileName = URLEncoder.encode(fileName, StandardCharsets.UTF_8.toString()).replaceAll("\\+", "%20");

        response.setContentType(contentType);
        response.setHeader("Content-Disposition", "attachment; filename*=UTF-8''" + encodedFileName);
        response.setContentLength(bytes.length);
        response.getOutputStream().write(bytes);
        response.getOutputStream().flush();
    }

    /**
     * 생성 파일(answer_file) 다운로드 — 로그인 사용자가 서버가 안내한 파일만 전달한다.
     * 실패(만료 포함) 시에는 파일 대신 successYn/returnMsg JSON을 반환한다.
     */
    @RequestMapping(value = "/ai/chatbot/downloadGeneratedFile.do", method = RequestMethod.POST)
    public ModelAndView downloadGeneratedFile(@RequestBody Map<String, String> body, HttpServletResponse response) throws Exception {
        String downloadUrl = body != null ? body.get("downloadUrl") : null;
        Map<String, Object> resultMap = chatbotService.downloadGeneratedFile(downloadUrl, SessionUtil.getUserId());
        if (!Boolean.TRUE.equals(resultMap.get("successYn"))) {
            return new ModelAndView("jsonView", resultMap);
        }

        byte[] bytes = (byte[]) resultMap.get("fileBytes");
        String encodedFileName = URLEncoder.encode((String) resultMap.get("fileName"), StandardCharsets.UTF_8.toString()).replaceAll("\\+", "%20");
        response.setContentType((String) resultMap.get("mimeType"));
        response.setHeader("Content-Disposition", "attachment; filename*=UTF-8''" + encodedFileName);
        response.setContentLength(bytes.length);
        response.getOutputStream().write(bytes);
        response.getOutputStream().flush();
        return null;
    }

    /**
     * 즉시번역(드래그 선택 번역) — 채팅 로그를 남기지 않는 동기 번역 호출.
     */
    @RequestMapping("/ai/chatbot/instantTranslate.do")
    public @ResponseBody Map<String, Object> instantTranslate(@RequestBody ChatbotVO dataVO) throws Exception {
        Map<String, Object> resultMap = new HashMap<>();

        if (dataVO.getContent() == null || dataVO.getContent().trim().isEmpty()) {
            resultMap.put("success", false);
            resultMap.put("message", "번역할 내용이 없습니다.");
            return resultMap;
        }

        String translatedText = chatbotService.instantTranslate(dataVO.getContent(), dataVO.getTargetLang(), dataVO.getTone());
        if (translatedText == null) {
            resultMap.put("success", false);
            resultMap.put("message", "번역에 실패했습니다. 잠시 후 다시 시도해 주세요.");
            return resultMap;
        }

        resultMap.put("success", true);
        resultMap.put("translatedText", translatedText);
        return resultMap;
    }

    /**
     * 방사형 차트 데이터 조회 — prompt를 받아 AI가 생성한 차트용 JSON 문자열을 반환한다.
     */
    @RequestMapping("/ai/chatbot/getPsychologyChartData.do")
    public @ResponseBody Map<String, Object> getPsychologyChartData(@RequestBody Map<String, String> body) {
        Map<String, Object> resultMap = new HashMap<>();
        try {
            String prompt = body != null ? body.get("prompt") : null;
            if (prompt == null || prompt.trim().isEmpty()) {
                resultMap.put("successYn", false);
                resultMap.put("returnMsg", "prompt가 비어 있습니다.");
                return resultMap;
            }
            String chartData = chatbotService.getPsychologyChartData(prompt);
            if (chartData == null) {
                resultMap.put("successYn", false);
                resultMap.put("returnMsg", "차트 데이터 생성에 실패하였습니다.");
                return resultMap;
            }
            resultMap.put("successYn", true);
            resultMap.put("chartData", chartData);
        } catch (Exception e) {
            log.error("getPsychologyChartData failed", e);
            resultMap.put("successYn", false);
            resultMap.put("returnMsg", "차트 데이터 생성 중 오류가 발생하였습니다. (" + e.getMessage() + ")");
        }
        return resultMap;
    }

    /**
     * 점심 추천 카드용 — prompt(메뉴명)로 음식 이미지(data URL)를 생성해 반환한다.
     */
    @RequestMapping("/ai/chatbot/getLunchMenuImageData.do")
    public @ResponseBody Map<String, Object> getLunchMenuImageData(@RequestBody Map<String, String> body) throws Exception {
        Map<String, Object> resultMap = new HashMap<>();
        String prompt = body != null ? body.get("prompt") : null;
        if (prompt == null || prompt.trim().isEmpty()) {
            resultMap.put("successYn", false);
            resultMap.put("returnMsg", "prompt가 비어 있습니다.");
            return resultMap;
        }
        List<String> menus = new ArrayList<>();
        menus.add(prompt.trim());
        resultMap.put("successYn", true);
        resultMap.put("items", chatbotService.getLunchFoodImagesForMenus(menus));
        return resultMap;
    }

    /**
     * PROPOSAL 에이전트 — 제안서 슬라이드 JSON을 이미지 기반 PPTX 파일로 변환하여 다운로드 응답한다.
     */
    @RequestMapping("/ai/chatbot/exportProposalPptx.do")
    public void exportProposalPptx(@RequestBody ChatbotVO dataVO, HttpServletResponse response) throws Exception {
        byte[] bytes = chatbotService.exportProposalPptx(dataVO.getContent(), dataVO.getAgentId());
        String baseName = (dataVO.getFileName() != null && !dataVO.getFileName().trim().isEmpty()
                ? dataVO.getFileName().trim() : "제안서");
        String fileName = baseName + ".pptx";
        String encodedFileName = URLEncoder.encode(fileName, StandardCharsets.UTF_8.toString()).replaceAll("\\+", "%20");
        response.setContentType("pptx");
        response.setHeader("Content-Disposition", "attachment; filename*=UTF-8''" + encodedFileName);
        response.setContentLength(bytes.length);
        response.getOutputStream().write(bytes);
        response.getOutputStream().flush();
    }

    @RequestMapping("/ai/chatbot/markChatFileOrphan.do")
    public @ResponseBody Map<String, Object> markChatFileOrphan(@RequestBody ChatbotVO dataVO, BindingResult bindingResult) throws Exception {
        Map<String, Object> resultMap = new HashMap<>();

        try {
            if (bindingResult.hasErrors()) {
                resultMap.put("successYn", false);
                resultMap.put("returnMsg", "요청사항을 실패하였습니다.");
                return resultMap;
            }

            resultMap = chatbotService.markChatFileOrphan(dataVO);

        } catch (Exception e) {
            resultMap.put("successYn", false);
            resultMap.put("returnMsg", "요청사항을 실패하였습니다. (" + e.getMessage() + ")");
        }

        return resultMap;
    }
}
