#!/usr/bin/env python3
"""Bind helper callers and unchanged built-in/downstream rank invariants."""
from pathlib import Path
src=Path(__file__).resolve().parents[3]/'android/app/src/main/java/ly/anoma/hex/own/prediction'
s=(src/'Sentence.kt').read_text();p=(src/'SentencePreparation.kt').read_text()
assert 'private val WORD = Regex("\\p{L}[\\p{L}\'’]*")'.replace('\\','\\\\') in s
assert 'val said = SentencePreparation.lastIds(text,numbers,WORD.toPattern()) ?: return null' in s
assert 'val chances = net.next(said)' in s and 'if (known[i] >= 0) byWord[known[i]] += chances[i]' in s
assert 'SentencePreparation.best(chances,most,among,fits)' in s
assert 'val start=text.indexOfLast{it in ".!?\\n"}+1' in p and 'word.matcher(text).region(start,text.length)' in p
assert 'val reach=SentenceNet.REACH' in p and 'val bounds=IntArray(reach*2)' in p
assert 'if(++at==reach)at=0' in p and 'if(count<reach)count++' in p
assert 'if(count==reach)at else 0' in p and 'numbers[spelling]?:numbers[spelling.lowercase()]?:-1' in p
assert 'if(chance==0f||count==most&&chance<=chances[top[count-1]]||!fits(word))continue' in p
assert 'while(at<count&&!(chances[top[at]]<chance))at++' in p
assert 'const val SOON = 90_000_000L' in s and 'request.delivered || strip != null && System.nanoTime() - request.started > SOON' in s
assert 'useDownload(context)' in s and 'private const val DEEP = 0.7f' in s
print('Actual built-in context/token ids, probability projection and shared stable shortlist source bound; existing 90ms budget/blend/generation unchanged.')
