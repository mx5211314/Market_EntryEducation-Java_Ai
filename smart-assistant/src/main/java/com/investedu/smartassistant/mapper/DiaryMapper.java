package com.investedu.smartassistant.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.investedu.smartassistant.entity.Diary;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface DiaryMapper extends BaseMapper<Diary> {
    @org.apache.ibatis.annotations.Select("SELECT * FROM diary WHERE id = #{id} FOR UPDATE")
    Diary lockForAudit(@org.apache.ibatis.annotations.Param("id") Long id);
}
