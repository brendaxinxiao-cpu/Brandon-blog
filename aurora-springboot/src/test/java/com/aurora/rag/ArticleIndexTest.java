package com.aurora.rag;

import com.aurora.entity.Article;
import com.aurora.mapper.ArticleMapper;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.Test;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ArticleIndexTest {
    @Test
    void splitRespectsMarkdownAndUnicode() {
        String prefix = String.join("", Collections.nCopies(500, "文"));
        String text = prefix + "\n## 检索\n" + prefix;
        List<String> parts = ArticleChunks.split(text);
        assertEquals(prefix, parts.get(0));
        assertTrue(parts.get(1).contains("## 检索"));
        assertTrue(parts.get(1).startsWith("文"));
        String longLine = "a" + String.join("", Collections.nCopies(2000, "😀"));
        for (String part : ArticleChunks.split(longLine)) {
            assertTrue(part.length() <= 800);
            assertFalse(Character.isHighSurrogate(part.charAt(part.length() - 1)));
            assertFalse(Character.isLowSurrogate(part.charAt(0)));
        }
        assertTrue(ArticleChunks.split(" \r\n").isEmpty());
    }

    @Test
    void changesAndVisibility() throws Exception {
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), "test"), Article.class);
        ArticleMapper db = mock(ArticleMapper.class);
        Article article = Article.builder().id(7).articleTitle("笔记").articleContent("向量检索")
                .status(3).isDelete(0).build();
        List<Article> visible = new ArrayList<>();
        when(db.selectList(any())).thenReturn(visible);
        when(db.selectBatchIds(any())).thenReturn(Collections.singletonList(article));
        ArticleIndex index = new ArticleIndex(db);
        ArticleIndex.Changed change = new ArticleIndex.Changed(Collections.singletonList(7));
        try {
            index.refresh(change);
            assertTrue(index.search("向量").isEmpty());
            article.setStatus(1);
            visible.add(article);
            index.refresh(change);
            assertEquals(7, index.search("向量").get(0).getArticleId().intValue());
            article.setArticleContent("Lucene");
            assertTrue(index.search("向量").isEmpty());
            index.refresh(change);
            assertEquals(1, index.search("lucene").size());
            visible.clear();
            assertTrue(index.search("lucene").isEmpty());
            article.setIsDelete(1);
            index.refresh(change);
            visible.add(article);
            assertTrue(index.search("lucene").isEmpty());
            article.setIsDelete(0);
            index.refresh(change);
            assertEquals(1, index.search("lucene").size());
            index.close();
            index = new ArticleIndex(db);
            assertEquals("Lucene", index.search("Lucene").get(0).getContent());
            article.setPassword("protected");
            index.refresh(change);
            assertTrue(index.search("lucene").isEmpty());
        } finally {
            index.close();
        }
    }
}
