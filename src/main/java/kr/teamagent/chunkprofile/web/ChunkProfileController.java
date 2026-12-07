package kr.teamagent.chunkprofile.web;

import java.util.HashMap;
import java.util.List;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.servlet.ModelAndView;

import kr.teamagent.chunkprofile.service.ChunkProfileVO;
import kr.teamagent.chunkprofile.service.impl.ChunkProfileServiceImpl;
import kr.teamagent.common.permission.RequirePermission;
import kr.teamagent.common.web.BaseController;

/**
 * 청킹 프로파일 (/chunkProfile) — 화면 메뉴 SRC_PATH '/chunk-profile'(ME000044)
 *
 * 정책 조회는 READ, 정책 변경·문서 배정 변경은 FUNC 권한.
 * 문서 저장소 화면의 배정 변경도 이 API를 쓴다 — 배정은 청킹 정책의 일부라 '/chunk-profile' 수정 권한자만 바꾼다.
 * 업무 규칙 위반은 IllegalArgumentException → result FAIL + msg
 */
@Controller
@RequestMapping("/chunkProfile")
public class ChunkProfileController extends BaseController<Object> {

    private static final String MENU = "/chunk-profile";

    @Autowired
    private ChunkProfileServiceImpl chunkProfileService;

    /** 상단 통계 */
    @RequirePermission(menu = MENU, type = RequirePermission.Type.READ)
    @RequestMapping(value = "/selectSummary.do", method = RequestMethod.POST)
    @ResponseBody
    public ModelAndView selectSummary() throws Exception {
        HashMap<String, Object> resultMap = new HashMap<>();
        resultMap.put("data", chunkProfileService.selectChunkProfileSummary());
        return makeSuccessJsonData(resultMap);
    }

    /** 프로파일 목록 (판정 순서, 기본 프로파일은 마지막) */
    @RequirePermission(menu = MENU, type = RequirePermission.Type.READ)
    @RequestMapping(value = "/selectList.do", method = RequestMethod.POST)
    @ResponseBody
    public ModelAndView selectList() throws Exception {
        HashMap<String, Object> resultMap = new HashMap<>();
        resultMap.put("dataList", chunkProfileService.selectChunkProfileList());
        return makeSuccessJsonData(resultMap);
    }

    /** 프로파일 저장 — 크기 3개·사용 여부만 반영 (profId 필수) */
    @RequirePermission(menu = MENU, type = RequirePermission.Type.FUNC)
    @RequestMapping(value = "/save.do", method = RequestMethod.POST)
    @ResponseBody
    public ModelAndView save(@RequestBody ChunkProfileVO param) throws Exception {
        try {
            HashMap<String, Object> resultMap = new HashMap<>();
            resultMap.put("data", chunkProfileService.saveChunkProfile(param));
            return makeSuccessJsonData(resultMap);
        } catch (IllegalArgumentException e) {
            return makeFailJsonData(e.getMessage());
        }
    }

    /** 판정 순서 일괄 변경 — [{ profId, sortOrd }] */
    @RequirePermission(menu = MENU, type = RequirePermission.Type.FUNC)
    @RequestMapping(value = "/updateOrder.do", method = RequestMethod.POST)
    @ResponseBody
    public ModelAndView updateOrder(@RequestBody List<ChunkProfileVO> orderList) throws Exception {
        try {
            chunkProfileService.updateChunkProfileOrder(orderList);
            return makeSuccessJsonData();
        } catch (IllegalArgumentException e) {
            return makeFailJsonData(e.getMessage());
        }
    }

    /** 재색인 영향 조회 — { profIdList } */
    @RequirePermission(menu = MENU, type = RequirePermission.Type.READ)
    @RequestMapping(value = "/selectReindexImpact.do", method = RequestMethod.POST)
    @ResponseBody
    public ModelAndView selectReindexImpact(@RequestBody ChunkProfileVO param) throws Exception {
        HashMap<String, Object> resultMap = new HashMap<>();
        resultMap.put("data", chunkProfileService.selectReindexImpact(param.getProfIdList()));
        return makeSuccessJsonData(resultMap);
    }

    /** 재색인 요청 기록 — { profIdList }. 실제 재구축은 데이터셋 화면에서 */
    @RequirePermission(menu = MENU, type = RequirePermission.Type.FUNC)
    @RequestMapping(value = "/requestReindex.do", method = RequestMethod.POST)
    @ResponseBody
    public ModelAndView requestReindex(@RequestBody ChunkProfileVO param) throws Exception {
        try {
            HashMap<String, Object> resultMap = new HashMap<>();
            resultMap.put("data", chunkProfileService.requestReindex(param.getProfIdList()));
            return makeSuccessJsonData(resultMap);
        } catch (IllegalArgumentException e) {
            return makeFailJsonData(e.getMessage());
        }
    }

    /** 문서 배정 근거 (지표·현재 배정) — { docFileId } */
    @RequirePermission(menu = MENU, type = RequirePermission.Type.READ)
    @RequestMapping(value = "/selectDocMetric.do", method = RequestMethod.POST)
    @ResponseBody
    public ModelAndView selectDocMetric(@RequestBody ChunkProfileVO param) throws Exception {
        try {
            ChunkProfileVO.DocMetricVO data = chunkProfileService.selectDocMetric(param.getDocFileId());
            if (data == null) {
                return makeFailJsonData("문서를 찾을 수 없습니다.");
            }
            HashMap<String, Object> resultMap = new HashMap<>();
            resultMap.put("data", data);
            return makeSuccessJsonData(resultMap);
        } catch (IllegalArgumentException e) {
            return makeFailJsonData(e.getMessage());
        }
    }

    /** 문서 수동 배정 — { docFileId, profId, assignRsn } → { changed, datasetIdList } */
    @RequirePermission(menu = MENU, type = RequirePermission.Type.FUNC)
    @RequestMapping(value = "/assignDoc.do", method = RequestMethod.POST)
    @ResponseBody
    public ModelAndView assignDoc(@RequestBody ChunkProfileVO param) throws Exception {
        try {
            HashMap<String, Object> resultMap = new HashMap<>();
            resultMap.put("data", chunkProfileService.assignDocProfile(param));
            return makeSuccessJsonData(resultMap);
        } catch (IllegalArgumentException e) {
            return makeFailJsonData(e.getMessage());
        }
    }

    /** 미배정 문서 목록 ('판정 실행' 모달, 한 번에 판정하는 건수까지) */
    @RequirePermission(menu = MENU, type = RequirePermission.Type.READ)
    @RequestMapping(value = "/selectUnassignedDocList.do", method = RequestMethod.POST)
    @ResponseBody
    public ModelAndView selectUnassignedDocList() throws Exception {
        HashMap<String, Object> resultMap = new HashMap<>();
        resultMap.put("dataList", chunkProfileService.selectUnassignedDocList());
        return makeSuccessJsonData(resultMap);
    }

    /** 미배정 문서 판정 실행 — RAG 프로파일러 동기 호출 → { resultList, remainCnt } */
    @RequirePermission(menu = MENU, type = RequirePermission.Type.FUNC)
    @RequestMapping(value = "/runDocProfile.do", method = RequestMethod.POST)
    @ResponseBody
    public ModelAndView runDocProfile() throws Exception {
        try {
            HashMap<String, Object> resultMap = new HashMap<>();
            resultMap.put("data", chunkProfileService.runDocProfile());
            return makeSuccessJsonData(resultMap);
        } catch (IllegalStateException e) {
            return makeFailJsonData(e.getMessage());
        }
    }

    /** 자동 판정으로 되돌리기 — { docFileId } → { changed, datasetIdList } */
    @RequirePermission(menu = MENU, type = RequirePermission.Type.FUNC)
    @RequestMapping(value = "/resetDocAssign.do", method = RequestMethod.POST)
    @ResponseBody
    public ModelAndView resetDocAssign(@RequestBody ChunkProfileVO param) throws Exception {
        try {
            HashMap<String, Object> resultMap = new HashMap<>();
            resultMap.put("data", chunkProfileService.resetDocProfile(param));
            return makeSuccessJsonData(resultMap);
        } catch (IllegalArgumentException e) {
            return makeFailJsonData(e.getMessage());
        }
    }
}
