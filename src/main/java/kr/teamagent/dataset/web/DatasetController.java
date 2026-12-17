package kr.teamagent.dataset.web;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Set;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.servlet.ModelAndView;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import kr.teamagent.common.web.BaseController;
import kr.teamagent.dataset.service.DatasetVO;
import kr.teamagent.dataset.service.impl.DatasetServiceImpl;

@Controller
@RequestMapping("/dataset")
public class DatasetController extends BaseController {
    @Autowired
    private DatasetServiceImpl docDatasetService;

    /**
     * 데이터셋 요약 조회 API
     * @return { data: DatasetVO }
     * @throws Exception
     */
    @RequestMapping(value = "/selectDatasetSummary.do")
    @ResponseBody
    public ModelAndView summary() throws Exception {
        HashMap<String, Object> resultMap = new HashMap<>();
        resultMap.put("data", docDatasetService.selectDatasetSummary());
        return new ModelAndView("jsonView", resultMap);
    }

    /**
     * 데이터셋 목록 조회 API
     * @return { dataList: DatasetVO[] }
     * @throws Exception
     */
    @RequestMapping(value = "/selectDatasetList.do")
    @ResponseBody
    public ModelAndView list() throws Exception {
        HashMap<String, Object> resultMap = new HashMap<>();
        resultMap.put("dataList", docDatasetService.selectDatasetList());
        return new ModelAndView("jsonView", resultMap);
    }

    /**
     * 데이터셋 단건 조회 API
     * @param datasetVO 데이터셋 정보
     * @return { data: DatasetVO }
     * @throws Exception
     */
    @RequestMapping(value = "/selectDataset.do")
    @ResponseBody
    public ModelAndView select(@RequestBody DatasetVO datasetVO) throws Exception {
        HashMap<String, Object> resultMap = new HashMap<>();
        resultMap.put("data", docDatasetService.selectDataset(datasetVO));
        resultMap.put("dsDocList", docDatasetService.selectDsDocList(datasetVO));
        resultMap.put("dsUrlList", docDatasetService.selectDsUrlList(datasetVO));
        return new ModelAndView("jsonView", resultMap);
    }

    /**
     * 데이터셋 문서 및 URL 목록 조회 API
     * @param datasetVO 데이터셋 정보
     * @return { dataList: DatasetVO[] }
     * @throws Exception
     */
    @RequestMapping(value = "/selectDatasetSrcList.do")
    @ResponseBody
    public ModelAndView selectDatasetSrcList(@RequestBody DatasetVO datasetVO) throws Exception {
        HashMap<String, Object> resultMap = new HashMap<>();
        resultMap.put("categoryList", docDatasetService.selectCategoryList(datasetVO));
        resultMap.put("docList", docDatasetService.selectDatasetDocList(datasetVO));
        resultMap.put("urlList", docDatasetService.selectDatasetUrlList(datasetVO));
        return new ModelAndView("jsonView", resultMap);
    }

    /**
     * 선택한 문서의 청킹 프로파일 분포 API (데이터셋 모달 안내용)
     * @param datasetVO docFileIdList [{ docFileId }]
     * @return { dataList: [{ profId, profCd, profNm, chunkSize, chunkOverlap, docCnt }] } — profId 가 null 인 행 = 아직 판정 안 된 문서
     * @throws Exception
     */
    @RequestMapping(value = "/selectDocProfDist.do", method = RequestMethod.POST)
    @ResponseBody
    public ModelAndView selectDocProfDist(@RequestBody DatasetVO datasetVO) throws Exception {
        HashMap<String, Object> resultMap = new HashMap<>();
        resultMap.put("dataList", docDatasetService.selectDocProfDist(datasetVO));
        return new ModelAndView("jsonView", resultMap);
    }

    /**
     * 데이터셋 등록/수정 API
     * @param datasetVO 데이터셋 정보
     * @return { data: DatasetVO }
     * @throws Exception
     */
    @RequestMapping(value = "/save.do", method = RequestMethod.POST)
    @ResponseBody
    public ModelAndView save(@RequestBody DatasetVO datasetVO) throws Exception {
        HashMap<String, Object> resultMap = new HashMap<>();
        try {
            resultMap.put("data", docDatasetService.saveDataset(datasetVO));
        } catch (IllegalArgumentException e) {
            return makeFailJsonData(e.getMessage());
        }
        resultMap.put("datasetId", datasetVO.getDatasetId());
        return new ModelAndView("jsonView", resultMap);
    }

    /**
     * 데이터셋 구축 진행 스트림 중계 API
     * @param datasetId 저장된 데이터셋 ID
     * @return SSE stream
     * @throws Exception
     */
    @RequestMapping(value = "/buildStream.do", method = RequestMethod.GET, produces = "text/event-stream")
    @ResponseBody
    public SseEmitter buildStream(
          @RequestParam("datasetId") String datasetId,
          @RequestParam(value = "update_type", required = false, defaultValue = "init") String updateType,
          @RequestParam(value = "add_doc_file_ids", required = false) List<String> addDocFileIds,
          @RequestParam(value = "delete_doc_file_ids", required = false) List<String> deleteDocFileIds,
          @RequestParam(value = "vector_diff_yn", required = false) String vectorDiffYn
    ) throws Exception {
      List<String> safeAddDocFileIds = addDocFileIds != null ? addDocFileIds : Collections.emptyList();
      List<String> safeDeleteDocFileIds = deleteDocFileIds != null ? deleteDocFileIds : Collections.emptyList();
      Set<String> allowed = Set.of("init", "add", "replace_all", "delete_some");
      if (!allowed.contains(updateType)) {
          throw new IllegalArgumentException("지원하지 않는 update_type: " + updateType);
      }
      return docDatasetService.streamDatasetBuild(datasetId, updateType, safeAddDocFileIds, safeDeleteDocFileIds, vectorDiffYn);
    }

    /**
     * 데이터셋 useYn 수정
     * @param datasetVO 데이터셋 정보
     * @return { data: DatasetVO }
     * @throws Exception
     */
    @RequestMapping(value = "/updateDataSetStatus.do", method = RequestMethod.POST)
    @ResponseBody
    public ModelAndView updateDataSetStatus(@RequestBody DatasetVO datasetVO) throws Exception {
        HashMap<String, Object> resultMap = new HashMap<>();
        resultMap.put("data", docDatasetService.updateDataSetStatus(datasetVO));
        return new ModelAndView("jsonView", resultMap);
    }

    /**
     * 데이터셋 삭제 API
     * @param datasetVO 데이터셋 정보
     * @return { data: DatasetVO }
     * @throws Exception
     */
    @RequestMapping(value = "/deleteDataset.do", method = RequestMethod.POST)
    @ResponseBody
    public ModelAndView deleteDataset(@RequestBody DatasetVO datasetVO) throws Exception {
        if (datasetVO == null || datasetVO.getDatasetId() == null || datasetVO.getDatasetId().trim().isEmpty()) {
            return makeFailJsonData("데이터셋ID가 없습니다.");
        }
        HashMap<String, Object> resultMap = new HashMap<>();
        resultMap.put("data", docDatasetService.deleteDataset(datasetVO));
        return new ModelAndView("jsonView", resultMap);
    }

    /**
     * 데이터셋 매핑 이력 목록 조회 API
     * @param datasetVO 데이터셋 정보
     * @return { dataList: DatasetVO[] }
     * @throws Exception
     */
    @RequestMapping(value = "/selectDsHistList.do")
    @ResponseBody
    public ModelAndView selectDsHistList(@RequestBody DatasetVO datasetVO) throws Exception {
        HashMap<String, Object> resultMap = new HashMap<>();
        resultMap.put("dataList", docDatasetService.selectDsHistList(datasetVO));
        resultMap.put("totalCnt", docDatasetService.selectDsHistListCnt(datasetVO));
        return new ModelAndView("jsonView", resultMap);
    }
    
    /**
     * 데이터셋 변경 이력 삭제 API
     * @param datasetVO 데이터셋 정보
     * @return { data: DatasetVO }
     * @throws Exception
     */
    @RequestMapping(value = "/deleteDocDatasetHistory.do", method = RequestMethod.POST)
    @ResponseBody
    public ModelAndView deleteDocDatasetHistory(@RequestBody DatasetVO datasetVO) throws Exception {
        HashMap<String, Object> resultMap = new HashMap<>();
        resultMap.put("data", docDatasetService.deleteDocDatasetHistory(datasetVO));
        return new ModelAndView("jsonView", resultMap);
    }

    /**
     * 데이터셋 변경 이력 등록 API
     * @param datasetVO 데이터셋 정보
     * @return { data: DatasetVO }
     * @throws Exception
     */
    @RequestMapping(value = "/saveDocDatasetHistory.do", method = RequestMethod.POST)
    @ResponseBody
    public ModelAndView saveDocDatasetHistory(@RequestBody DatasetVO datasetVO) throws Exception {
        HashMap<String, Object> resultMap = new HashMap<>();
        resultMap.put("data", docDatasetService.insertDocDatasetHistory(datasetVO));
        return new ModelAndView("jsonView", resultMap);
    }

    /**
     * 데이터셋 검색 테스트 API (외부 query_test 결과를 그대로 화면에 전달)
     * 요청 본문 예: { "datasetId"|"dataset_id", "query", "topK"|"top_k"(선택), "smlThreshold"|"sml_threshold"(선택) }
     * @return { data: [ { sort, score, text, metadata }, ... ] }
     * @throws Exception
     */
    @RequestMapping(value = "/testDataSet.do", method = RequestMethod.POST)
    @ResponseBody
    public ModelAndView testDataSet(@RequestBody DatasetVO datasetVO) throws Exception {
        if (datasetVO == null || datasetVO.getDatasetId() == null || datasetVO.getDatasetId().trim().isEmpty()) {
            return makeFailJsonData("데이터셋ID가 없습니다.");
        }
        if (datasetVO.getQuery() == null || datasetVO.getQuery().trim().isEmpty()) {
            return makeFailJsonData("질의(query)가 없습니다.");
        }
        try {
            HashMap<String, Object> resultMap = new HashMap<>();
            resultMap.put("data", docDatasetService.testDataSet(datasetVO));
            return new ModelAndView("jsonView", resultMap);
        } catch (Exception e) {
            String msg = e.getMessage();
            return makeFailJsonData(msg != null && !msg.isEmpty() ? msg : "dataset test 호출에 실패했습니다.");
        }
    }

}
