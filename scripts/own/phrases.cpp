// Learn conditional phrase probabilities from deduplicated clauses. Sort once, then
// walk adjacent suffixes. Sentence boundaries count against continuing a thought.
#include <algorithm>
#include <fstream>
#include <iostream>
#include <sstream>
#include <string>
#include <unordered_map>
#include <vector>

using namespace std;

int main(int argc, char **argv) {
    if (argc != 2) return 1;
    constexpr int history = 5, future = 5;
    unordered_map<string, int> ids;
    vector<string> words{""};
    vector<int> tokens, starts;
    for (string line; getline(cin, line);) {
        istringstream row(line);
        for (string word; row >> word;) {
            auto [entry, added] = ids.emplace(word, words.size());
            if (added) words.push_back(word);
            starts.push_back(tokens.size());
            tokens.push_back(entry->second);
        }
        tokens.push_back(0);
    }
    auto at = [&](int i, int offset) { return tokens[starts[i] + offset]; };
    auto same = [&](int a, int b, int count) {
        for (int k = 0; k < count; ++k)
            if (!at(a, k) || at(a, k) != at(b, k)) return false;
        return true;
    };
    auto phrase = [&](int i, int offset, int count) {
        string result;
        for (int k = 0; k < count; ++k) {
            if (k) result += ' ';
            result += words[at(i, k + offset)];
        }
        return result;
    };
    sort(starts.begin(), starts.end(), [&](int a, int b) {
        for (int k = 0; k < history + future; ++k) {
            if (tokens[a + k] != tokens[b + k]) return tokens[a + k] < tokens[b + k];
            if (!tokens[a + k]) break;
        }
        return false;
    });
    vector<string> rows;
    for (int n = 1; n <= history; ++n) {
        for (int i = 0, end; i < int(starts.size()); i = end) {
            end = i + 1;
            while (end < int(starts.size()) && same(i, end, n)) ++end;
            if (end - i < 4) continue;
            // Group next pairs, then extend only when the longer phrase is well supported.
            int first = i, last = end, length = 0, confidence = 0;
            for (int k = 2; k <= future; ++k) {
                int best = 0, second = 0, pick = first;
                for (int j = first, stop; j < last; j = stop) {
                    stop = j + 1;
                    while (stop < last && same(j, stop, n + k)) ++stop;
                    int count = stop - j;
                    if (count > best) {
                        second = best;
                        best = count;
                        pick = j;
                    } else second = max(second, count);
                }
                if (best < 4 || best <= second) break;
                if (k == 2) {
                    // Discount rare contexts and nearly tied choices.
                    confidence = 1000. * (best - 1) / (end - i + 12) *
                        min(1., (best - second) * 3. / best);
                    if (confidence < (n == 1 ? 90 : 22)) break;
                } else if (best * 2 < last - first) break;
                first = pick;
                last = first + best;
                length = k;
            }
            if (length)
                rows.push_back(phrase(i, 0, n) + "\t" + to_string(confidence) + "\t" + phrase(first, n, length));
        }
    }
    sort(rows.begin(), rows.end());
    ofstream out(argv[1]);
    for (const string &row : rows) out << row << '\n';
    cout << argv[1] << " " << rows.size() << " contexts\n";
    return out.flush() ? 0 : 1;
}
