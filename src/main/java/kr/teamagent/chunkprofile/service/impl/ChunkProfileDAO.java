package kr.teamagent.chunkprofile.service.impl;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Repository;

import egovframework.com.cmm.service.impl.EgovComAbstractDAO;
import kr.teamagent.chunkprofile.service.ChunkProfileVO;
import kr.teamagent.chunkprofile.service.ChunkProfileVO.DocJudgeVO;
import kr.teamagent.chunkprofile.service.ChunkProfileVO.DocMetricVO;
import kr.teamagent.chunkprofile.service.ChunkProfileVO.ReindexDatasetVO;
import kr.teamagent.chunkprofile.service.ChunkProfileVO.SummaryVO;

@Repository
public class ChunkProfileDAO extends EgovComAbstractDAO {

    public SummaryVO selectChunkProfileSummary() throws Exception {
        return selectOne("chunkprofile.selectChunkProfileSummary");
    }

    public List<ChunkProfileVO> selectChunkProfileList() throws Exception {
        return selectList("chunkprofile.selectChunkProfileList");
    }

    public ChunkProfileVO selectChunkProfile(String profId) throws Exception {
        return selectOne("chunkprofile.selectChunkProfile", profId);
    }

    public ChunkProfileVO selectDefaultChunkProfile() throws Exception {
        return selectOne("chunkprofile.selectDefaultChunkProfile");
    }

    public int updateChunkSize(ChunkProfileVO vo) throws Exception {
        return update("chunkprofile.updateChunkSize", vo);
    }

    public int updateUseYn(ChunkProfileVO vo) throws Exception {
        return update("chunkprofile.updateUseYn", vo);
    }

    public int updateChunkProfileOrder(List<ChunkProfileVO> list, String modifyUserId) throws Exception {
        Map<String, Object> param = new HashMap<>();
        param.put("list", list);
        param.put("modifyUserId", modifyUserId);
        return update("chunkprofile.updateChunkProfileOrder", param);
    }

    public List<ChunkProfileVO> selectReindexTargetList(List<String> profIdList) throws Exception {
        Map<String, Object> param = new HashMap<>();
        param.put("profIdList", profIdList);
        return selectList("chunkprofile.selectReindexTargetList", param);
    }

    public List<ReindexDatasetVO> selectReindexDatasetList(List<String> profIdList, boolean includeUnassigned) throws Exception {
        Map<String, Object> param = new HashMap<>();
        param.put("profIdList", profIdList);
        param.put("includeUnassigned", includeUnassigned ? "Y" : "N");
        return selectList("chunkprofile.selectReindexDatasetList", param);
    }

    public Map<String, Object> selectDocCount() throws Exception {
        return selectOne("chunkprofile.selectDocCount");
    }

    public int updateReindexRequest(ChunkProfileVO vo) throws Exception {
        return update("chunkprofile.updateReindexRequest", vo);
    }

    public DocMetricVO selectDocMetric(String docFileId) throws Exception {
        return selectOne("chunkprofile.selectDocMetric", docFileId);
    }

    public String selectDocProfId(String docFileId) throws Exception {
        return selectOne("chunkprofile.selectDocProfId", docFileId);
    }

    public List<String> selectDocProfDatasetIdList(String docFileId) throws Exception {
        return selectList("chunkprofile.selectDocProfDatasetIdList", docFileId);
    }

    public int updateDocProfManual(ChunkProfileVO vo) throws Exception {
        return update("chunkprofile.updateDocProfManual", vo);
    }

    public int updateDocProfAuto(ChunkProfileVO vo) throws Exception {
        return update("chunkprofile.updateDocProfAuto", vo);
    }

    public List<ChunkProfileVO> selectDocProfDist(List<String> docFileIdList) throws Exception {
        Map<String, Object> param = new HashMap<>();
        param.put("docFileIdList", docFileIdList);
        return selectList("chunkprofile.selectDocProfDist", param);
    }

    /** 미배정·자동 배정 파일 문서 (판정 실행 대상) — 오래된 문서부터 limit 건 */
    public List<DocJudgeVO> selectUnassignedDocList(int limit) throws Exception {
        return selectList("chunkprofile.selectUnassignedDocList", limit);
    }
}
